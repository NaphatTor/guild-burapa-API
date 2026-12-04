package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.registration.service.MembershipRegistrationService;

import com.burapa.guildseedfinder.common.error.*;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.*;
import com.google.firebase.auth.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MembershipRegistrationServiceTest {
    Firestore db;
    FirebaseAuth auth;
    Transaction tx;
    MembershipRegistrationService service;
    DocumentReference requestRef, userRef, indexRef, memberRef;
    DocumentSnapshot request, user, index, member;
    QuerySnapshot allUsers;
    UserRecord firebaseUser;
    final UserProfile admin = new UserProfile("admin", "admin", UserRole.ADMIN, null, true);

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach @SuppressWarnings("unchecked")
    void setup() throws Exception {
        db = mock(Firestore.class); auth = mock(FirebaseAuth.class); tx = mock(Transaction.class);
        firebaseUser = mock(UserRecord.class);
        UserInfo provider = mock(UserInfo.class);
        when(provider.getProviderId()).thenReturn("google.com"); when(provider.getEmail()).thenReturn("member@example.test");
        when(firebaseUser.getProviderData()).thenReturn(new UserInfo[]{provider});
        when(auth.getUser("new-user")).thenReturn(firebaseUser);
        CollectionReference requests = mock(CollectionReference.class); CollectionReference users = mock(CollectionReference.class);
        CollectionReference usernames = mock(CollectionReference.class); CollectionReference members = mock(CollectionReference.class);
        when(db.collection("registrations")).thenReturn(requests); when(db.collection("users")).thenReturn(users);
        when(db.collection("usernames")).thenReturn(usernames); when(db.collection("members")).thenReturn(members);
        requestRef = mock(DocumentReference.class); userRef = mock(DocumentReference.class);
        indexRef = mock(DocumentReference.class); memberRef = mock(DocumentReference.class);
        when(requests.document("new-user")).thenReturn(requestRef); when(users.document("new-user")).thenReturn(userRef);
        when(usernames.document("newmember")).thenReturn(indexRef); when(members.document("m1")).thenReturn(memberRef);
        request = mock(DocumentSnapshot.class); user = mock(DocumentSnapshot.class);
        index = mock(DocumentSnapshot.class); member = mock(DocumentSnapshot.class); allUsers = mock(QuerySnapshot.class);
        when(tx.get(requestRef)).thenReturn(ApiFutures.immediateFuture(request));
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(user));
        when(tx.get(indexRef)).thenReturn(ApiFutures.immediateFuture(index));
        when(tx.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member));
        when(tx.get(users)).thenReturn(ApiFutures.immediateFuture(allUsers)); when(allUsers.getDocuments()).thenReturn(List.of());
        when(requestRef.get()).thenReturn(ApiFutures.immediateFuture(request)); when(userRef.get()).thenReturn(ApiFutures.immediateFuture(user));
        when(member.exists()).thenReturn(true); when(member.getBoolean("active")).thenReturn(true);
        when(request.getId()).thenReturn("new-user"); when(request.getString("status")).thenReturn("PENDING");
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(call -> {
            Transaction.Function<Object> function = call.getArgument(0);
            try { return ApiFutures.immediateFuture(function.updateCallback(tx)); }
            catch (Exception error) { return ApiFutures.immediateFailedFuture(error); }
        });
        service = new MembershipRegistrationService(db, auth);
    }

    /** ทดสอบกรณี submissionReservesUsernameWithoutMakingAnIncompleteRequestApprovable */
    @Test void submissionReservesUsernameWithoutMakingAnIncompleteRequestApprovable() {
        MembershipRegistrationService.Registration result = service.submit("new-user", Map.of("gameName", " Player ", "username", "NewMember"));
        assertEquals("SETUP", result.status()); assertEquals("Player", result.gameName()); assertEquals("newmember", result.username());
        verify(tx).create(eq(requestRef), argThat((Map<String, Object> values) -> "SETUP".equals(values.get("status"))
                && !values.containsKey("role") && !values.containsKey("active")));
        verify(tx).create(eq(indexRef), argThat((Map<String, Object> values) -> "REGISTRATION".equals(values.get("state"))));
        verify(tx, never()).create(eq(userRef), any());
    }

    /** ทดสอบกรณี submissionIsIdempotentAndCannotReenableExistingProfiles */
    @Test void submissionIsIdempotentAndCannotReenableExistingProfiles() {
        when(request.exists()).thenReturn(true);
        assertEquals("PENDING", service.submit("new-user", Map.of("gameName", "Player", "username", "newmember")).status());
        verify(tx, never()).create(any(), any());
        when(user.exists()).thenReturn(true);
        assertThrows(ConflictException.class, () -> service.submit("new-user", Map.of("gameName", "Player", "username", "newmember")));
    }

    private void passwordLinked() {
        UserInfo password = mock(UserInfo.class);
        when(password.getProviderId()).thenReturn("password");
        when(firebaseUser.getEmail()).thenReturn("newmember@burapa-ed6dd.firebaseapp.com");
        UserInfo google = firebaseUser.getProviderData()[0];
        when(firebaseUser.getProviderData()).thenReturn(new UserInfo[]{google, password});
    }

    /**
     * จัดการงานใน reservedRequest
     *
     * @param status ข้อมูล status ชนิด String
     */
    private void reservedRequest(String status) {
        when(request.exists()).thenReturn(true); when(request.getString("status")).thenReturn(status);
        when(request.getString("username")).thenReturn("newmember"); when(request.getString("gameName")).thenReturn("Player");
        when(index.exists()).thenReturn(true); when(index.getString("uid")).thenReturn("new-user");
        when(index.getString("state")).thenReturn("REGISTRATION");
    }

    /** ทดสอบกรณี setupResumesOnlyAfterFirebaseConfirmsPasswordForReservedUsername */
    @Test void setupResumesOnlyAfterFirebaseConfirmsPasswordForReservedUsername() {
        reservedRequest("SETUP");
        assertEquals("SETUP", service.submit("new-user", Map.of("gameName", "Player", "username", "newmember")).status());
        verify(tx, never()).update(eq(requestRef), anyMap());
        passwordLinked();
        assertEquals("PENDING", service.submit("new-user", Map.of("gameName", "Player", "username", "newmember")).status());
        verify(tx).update(eq(requestRef), argThat((Map<String, Object> values) -> "PENDING".equals(values.get("status"))));
        verify(tx, never()).create(eq(userRef), any());
    }

    /** ทดสอบกรณี duplicateUsernameAndClientPasswordPayloadAreRejectedBeforeAnyWrite */
    @Test void duplicateUsernameAndClientPasswordPayloadAreRejectedBeforeAnyWrite() {
        when(index.exists()).thenReturn(true);
        assertThrows(ConflictException.class, () -> service.submit("new-user", Map.of("gameName", "Player", "username", "newmember")));
        assertThrows(InvalidRequestException.class, () -> service.submit("new-user", Map.of("gameName", "Player", "username", "newmember", "password", "do-not-store")));
        verify(tx, never()).create(any(), any());
    }

    /** ทดสอบกรณี approvalUsesChosenUsernameAndRequiresCompletedPasswordSetup */
    @Test void approvalUsesChosenUsernameAndRequiresCompletedPasswordSetup() {
        reservedRequest("PENDING");
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        passwordLinked();
        assertEquals("newmember", service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")).username());
        verify(tx).update(eq(indexRef), argThat((Map<String, Object> values) -> "ACTIVE".equals(values.get("state"))));
        when(request.getString("username")).thenReturn("different");
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
    }

    /** ทดสอบกรณี googleProviderAndEnabledAccountAreRequired */
    @Test void googleProviderAndEnabledAccountAreRequired() {
        when(firebaseUser.getProviderData()).thenReturn(new UserInfo[0]);
        assertThrows(AccessDeniedException.class, () -> service.status("new-user"));
        when(firebaseUser.isDisabled()).thenReturn(true);
        assertThrows(AccessDeniedException.class, () -> service.submit("new-user", Map.of("gameName", "Player")));
        verifyNoInteractions(tx);
    }

    /** ทดสอบกรณี newAndBlockedStatusAreDistinct */
    @Test void newAndBlockedStatusAreDistinct() {
        assertEquals("NEW", service.status("new-user").status());
        when(user.exists()).thenReturn(true);
        assertEquals("BLOCKED", service.status("new-user").status());
    }

    /** ทดสอบกรณี approvalCreatesOnlyMemberAndCommitsMappingWithRequest */
    @Test void approvalCreatesOnlyMemberAndCommitsMappingWithRequest() {
        when(request.exists()).thenReturn(true);
        UserProfile result = service.approve(admin, "new-user", Map.of("username", "NewMember", "memberId", "m1"));
        assertEquals(UserRole.MEMBER, result.role()); assertTrue(result.active()); assertEquals("m1", result.memberId());
        verify(tx).create(eq(userRef), argThat((Map<String, Object> values) -> "MEMBER".equals(values.get("role")) && Boolean.TRUE.equals(values.get("active"))));
        verify(tx).create(eq(indexRef), any());
        verify(tx).update(eq(requestRef), argThat((Map<String, Object> values) -> "APPROVED".equals(values.get("status"))));
    }

    /** ทดสอบกรณี duplicateMemberAndUsernameCannotBeClaimed */
    @Test void duplicateMemberAndUsernameCannotBeClaimed() {
        when(request.exists()).thenReturn(true);
        QueryDocumentSnapshot existing = mock(QueryDocumentSnapshot.class); when(existing.getString("memberId")).thenReturn("m1");
        when(allUsers.getDocuments()).thenReturn(List.of(existing));
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        when(existing.getString("memberId")).thenReturn("m2"); when(existing.getString("username")).thenReturn(" NewMember ");
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        verify(tx, never()).create(any(), any());
    }

    /** ทดสอบกรณี approvingAnApplicantWhoseGoogleAccountIsGoneIsAConflictNotAForbidden */
    @Test void approvingAnApplicantWhoseGoogleAccountIsGoneIsAConflictNotAForbidden() {
        when(request.exists()).thenReturn(true);
        when(firebaseUser.isDisabled()).thenReturn(true);
        // 403 would make the admin page believe the admin lost access.
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        verify(tx, never()).create(any(), any());
    }

    /** ทดสอบกรณี rejectingReleasesTheReservedUsernameAndUnlinksThePassword */
    @Test void rejectingReleasesTheReservedUsernameAndUnlinksThePassword() throws Exception {
        reservedRequest("PENDING");
        service.reject(admin, "new-user");
        verify(tx).update(eq(requestRef), argThat((Map<String, Object> values) -> "REJECTED".equals(values.get("status"))));
        verify(tx).delete(indexRef);
        verify(auth).updateUser(any(UserRecord.UpdateRequest.class));
    }

    /** ทดสอบกรณี rejectingNeverReleasesAReservationOwnedBySomeoneElse */
    @Test void rejectingNeverReleasesAReservationOwnedBySomeoneElse() throws Exception {
        reservedRequest("PENDING");
        when(index.getString("uid")).thenReturn("another-user");
        service.reject(admin, "new-user");
        verify(tx, never()).delete(any(DocumentReference.class));
        verify(auth, never()).updateUser(any(UserRecord.UpdateRequest.class));
    }

    /** ทดสอบกรณี clientsCannotChooseRolesAndNonAdminsCannotApprove */
    @Test void clientsCannotChooseRolesAndNonAdminsCannotApprove() {
        assertThrows(InvalidRequestException.class, () -> service.submit("new-user", Map.of("gameName", "Player", "role", "ADMIN")));
        assertThrows(InvalidRequestException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1", "role", "ADMIN")));
        assertThrows(AccessDeniedException.class, () -> service.approve(new UserProfile("u", "member", UserRole.MEMBER, "m1", true),
                "new-user", Map.of("username", "newmember", "memberId", "m1")));
        verifyNoInteractions(tx);
    }

    /** ทดสอบกรณี inactiveMemberAndRejectedRequestsCannotBeApproved */
    @Test void inactiveMemberAndRejectedRequestsCannotBeApproved() {
        when(request.exists()).thenReturn(true); when(member.getBoolean("active")).thenReturn(false);
        assertThrows(InvalidRequestException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        when(member.getBoolean("active")).thenReturn(true); when(request.getString("status")).thenReturn("REJECTED");
        assertThrows(ConflictException.class, () -> service.approve(admin, "new-user", Map.of("username", "newmember", "memberId", "m1")));
        verify(tx, never()).create(any(), any());
    }
}
