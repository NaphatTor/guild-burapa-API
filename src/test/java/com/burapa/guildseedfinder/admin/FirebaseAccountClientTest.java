package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import com.google.firebase.auth.UserRecord;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import org.mockito.InOrder;
import org.mockito.Mockito;

class FirebaseAccountClientTest {
    private final FirebaseAuth auth = mock(FirebaseAuth.class);
    private final FirebaseAccountClient client = new FirebaseAccountClient(auth);
    private final PendingAccount pending = new PendingAccount("uid", "member1", UserRole.MEMBER, "member-1");

    /** ทดสอบกรณี retryOfOwnedAuthUserDoesNotReplaceItsPassword */
    @Test
    void retryOfOwnedAuthUserDoesNotReplaceItsPassword() throws Exception {
        UserRecord existing = mock(UserRecord.class);
        when(existing.getEmail()).thenReturn(pending.internalEmail()); when(auth.getUser("uid")).thenReturn(existing);
        client.ensureUser(pending, "test123");
        verify(auth, never()).createUser(any()); verify(auth, never()).updateUser(any());
    }

    /** ทดสอบกรณี unrelatedAuthUserCannotBeAdopted */
    @Test
    void unrelatedAuthUserCannotBeAdopted() throws Exception {
        UserRecord existing = mock(UserRecord.class); when(existing.getEmail()).thenReturn("other@example.test");
        when(auth.getUser("uid")).thenReturn(existing);
        assertThrows(ConflictException.class, () -> client.ensureUser(pending, "test123"));
        verify(auth, never()).updateUser(any()); verify(auth, never()).createUser(any());
    }

    /** ทดสอบกรณี missingUserIsCreatedButSdkFailuresAreSanitized */
    @Test
    void missingUserIsCreatedButSdkFailuresAreSanitized() throws Exception {
        FirebaseAuthException missing = error(AuthErrorCode.USER_NOT_FOUND);
        FirebaseAuthException unavailable = error(null);
        when(auth.getUser("uid")).thenThrow(missing);
        client.ensureUser(pending, "test123"); verify(auth).createUser(any());
        when(auth.updateUser(any())).thenThrow(unavailable);
        assertThrows(DataUnavailableException.class, () -> client.resetPassword("uid", "test123"));
    }

    /** ทดสอบกรณี resetPasswordRevokesRefreshTokensAfterTheChange */
    @Test
    void resetPasswordRevokesRefreshTokensAfterTheChange() throws Exception {
        client.resetPassword("uid", "test123");
        InOrder order = Mockito.inOrder(auth);
        order.verify(auth).updateUser(any());
        order.verify(auth).revokeRefreshTokens("uid");
    }

    /** ทดสอบกรณี failedRevocationIsReportedAsUnavailableWithoutSdkDetail */
    @Test
    void failedRevocationIsReportedAsUnavailableWithoutSdkDetail() throws Exception {
        Mockito.doThrow(error(AuthErrorCode.USER_DISABLED)).when(auth).revokeRefreshTokens("uid");
        assertThrows(DataUnavailableException.class, () -> client.resetPassword("uid", "test123"));
    }

    /** ทดสอบกรณี missingResetTargetMapsToNotFound */
    @Test
    void missingResetTargetMapsToNotFound() throws Exception {
        FirebaseAuthException missing = error(AuthErrorCode.USER_NOT_FOUND);
        when(auth.updateUser(any())).thenThrow(missing);
        assertThrows(ResourceNotFoundException.class, () -> client.resetPassword("uid", "test123"));
    }

    /**
     * ส่งผลจาก error กลับให้ส่วนที่เรียกใช้
     *
     * @param code ค่า code ชนิด AuthErrorCode ที่เมธอดรับมา
     * @return ค่าชนิด FirebaseAuthException
     */
    private static FirebaseAuthException error(AuthErrorCode code) {
        FirebaseAuthException error = mock(FirebaseAuthException.class); when(error.getAuthErrorCode()).thenReturn(code);
        when(error.getMessage()).thenReturn("sensitive SDK detail"); return error;
    }
}
