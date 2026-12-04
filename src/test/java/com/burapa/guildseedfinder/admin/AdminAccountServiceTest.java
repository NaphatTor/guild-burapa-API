package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import org.mockito.InOrder;

class AdminAccountServiceTest {
    static final UserProfile ADMIN = new UserProfile("admin", "admin1", UserRole.ADMIN, null, true);
    private AdminAccountDao dao;
    private FirebaseAccountClient firebase;
    private AdminAccountService service;
    private final PendingAccount pending = new PendingAccount("new-uid", "member1", UserRole.MEMBER, "member-1");
    private final Map<String, Object> request = Map.of("username", " Member1 ", "temporaryPassword", "test123", "role", "MEMBER", "memberId", "member-1");

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach void setup() {
        dao = mock(AdminAccountDao.class); firebase = mock(FirebaseAccountClient.class);
        service = new AdminAccountService(dao, firebase);
        when(dao.reserve(any())).thenReturn(pending);
    }

    /** ทดสอบกรณี provisionsInFailClosedOrderAndReturnsOnlySummary */
    @Test
    void provisionsInFailClosedOrderAndReturnsOnlySummary() {
        UserProfile expected = new UserProfile("new-uid", "member1", UserRole.MEMBER, "member-1", true);
        when(dao.activate(pending)).thenReturn(expected);
        assertEquals(expected, service.create(ADMIN, request));
        InOrder order = inOrder(dao, firebase);
        order.verify(dao).reserve(any());
        order.verify(firebase).ensureUser(pending, "test123");
        order.verify(dao).prepare(pending);
        order.verify(firebase).enable("new-uid");
        order.verify(dao).activate(pending);
    }

    /** ทดสอบกรณี duplicateReservationDoesNotTouchAuth */
    @Test
    void duplicateReservationDoesNotTouchAuth() {
        when(dao.reserve(any())).thenThrow(new ConflictException());
        assertThrows(ConflictException.class, () -> service.create(ADMIN, request));
        verifyNoInteractions(firebase);
    }

    /** ทดสอบกรณี failedProfileWriteNeverEnablesAuthAccount */
    @Test
    void failedProfileWriteNeverEnablesAuthAccount() {
        doThrow(new DataUnavailableException()).when(dao).prepare(pending);
        assertThrows(DataUnavailableException.class, () -> service.create(ADMIN, request));
        verify(firebase, never()).enable(anyString()); verify(dao, never()).activate(any());
    }

    /** ทดสอบกรณี failedAuthEnableLeavesProfilePendingAndCanResumeWithSameUid */
    @Test
    void failedAuthEnableLeavesProfilePendingAndCanResumeWithSameUid() {
        doThrow(new DataUnavailableException()).doNothing().when(firebase).enable("new-uid");
        assertThrows(DataUnavailableException.class, () -> service.create(ADMIN, request));
        verify(dao, never()).activate(any());
        service.create(ADMIN, request);
        verify(dao).activate(pending); verify(firebase, times(2)).ensureUser(pending, "test123");
    }

    /** ทดสอบกรณี validationAndServiceAdminCheckRunBeforeDependencies */
    @Test
    void validationAndServiceAdminCheckRunBeforeDependencies() {
        for (UserProfile actor : new UserProfile[]{null, new UserProfile("m", "member1", UserRole.MEMBER, "member-1", true),
                new UserProfile("a", "admin1", UserRole.ADMIN, null, false)}) {
            assertThrows(AccessDeniedException.class, () -> service.create(actor, request));
            assertThrows(AccessDeniedException.class, () -> service.patch(actor, "u", Map.of("active", false)));
            assertThrows(AccessDeniedException.class, () -> service.resetPassword(actor, "u", Map.of("temporaryPassword", "test123")));
        }
        assertThrows(InvalidRequestException.class, () -> service.create(ADMIN, Map.of("username", "bad")));
        verifyNoInteractions(firebase); verify(dao, never()).reserve(any());
    }

    /** ทดสอบกรณี resetOnlyManagedAccountsAndNeverReturnsPassword */
    @Test
    void resetOnlyManagedAccountsAndNeverReturnsPassword() {
        when(dao.get("uid")).thenThrow(new ResourceNotFoundException());
        assertThrows(ResourceNotFoundException.class, () -> service.resetPassword(ADMIN, "uid", Map.of("temporaryPassword", "test123")));
        verifyNoInteractions(firebase);
        doReturn(new UserProfile("uid", "member1", UserRole.MEMBER, "member-1", false)).when(dao).get("uid");
        service.resetPassword(ADMIN, "uid", Map.of("temporaryPassword", "test123"));
        verify(firebase).resetPassword("uid", "test123");
    }
}
