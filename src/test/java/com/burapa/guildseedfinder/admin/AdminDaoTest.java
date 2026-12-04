package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.burapa.guildseedfinder.member.Model.MemberSummary;

class AdminDaoTest {
    private Firestore db;
    private Transaction tx;
    private CollectionReference usernames, users, members;
    private DocumentReference indexRef, userRef, memberRef;
    private DocumentSnapshot index, user, member;
    private QuerySnapshot userQuery;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach @SuppressWarnings("unchecked")
    void setup() throws Exception {
        db = mock(Firestore.class); tx = mock(Transaction.class);
        usernames = mock(CollectionReference.class); users = mock(CollectionReference.class); members = mock(CollectionReference.class);
        indexRef = mock(DocumentReference.class); userRef = mock(DocumentReference.class); memberRef = mock(DocumentReference.class);
        index = mock(DocumentSnapshot.class); user = mock(DocumentSnapshot.class); member = mock(DocumentSnapshot.class);
        userQuery = mock(QuerySnapshot.class);
        when(db.collection("usernames")).thenReturn(usernames); when(db.collection("users")).thenReturn(users);
        when(db.collection("members")).thenReturn(members);
        when(usernames.document("member1")).thenReturn(indexRef); when(users.document(anyString())).thenReturn(userRef);
        when(members.document("member-1")).thenReturn(memberRef);
        when(tx.get(indexRef)).thenReturn(ApiFutures.immediateFuture(index));
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(user));
        when(tx.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member));
        when(tx.get(users)).thenReturn(ApiFutures.immediateFuture(userQuery));
        when(userQuery.getDocuments()).thenReturn(List.of()); when(member.exists()).thenReturn(true);
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<Object> callback = invocation.getArgument(0);
            try { return ApiFutures.immediateFuture(callback.updateCallback(tx)); }
            catch (Exception exception) { return ApiFutures.immediateFailedFuture(exception); }
        });
    }

    /** ทดสอบกรณี reservationUsesCanonicalKeyAndContainsNoPassword */
    @Test
    void reservationUsesCanonicalKeyAndContainsNoPassword() {
        AdminRequestValidator.AccountCreate request = new AdminRequestValidator.AccountCreate("member1", "test123", UserRole.MEMBER, "member-1");
        PendingAccount pending = new AdminAccountDao(db).reserve(request);
        assertEquals("member1", pending.username()); assertNotNull(pending.uid());
        verify(tx).create(eq(indexRef), argThat((Map<String, Object> values) ->
                "PROVISIONING".equals(values.get("state")) && !values.containsKey("temporaryPassword")
                        && !values.containsKey("password") && pending.uid().equals(values.get("uid"))));
    }

    /** ทดสอบกรณี reservationRejectsLegacyUsernameCaseVariantAndMissingMember */
    @Test
    void reservationRejectsLegacyUsernameCaseVariantAndMissingMember() {
        QueryDocumentSnapshot legacy = mock(QueryDocumentSnapshot.class); when(legacy.getString("username")).thenReturn(" Member1 ");
        when(userQuery.getDocuments()).thenReturn(List.of(legacy));
        AdminRequestValidator.AccountCreate request = new AdminRequestValidator.AccountCreate("member1", "test123", UserRole.MEMBER, "member-1");
        assertThrows(ConflictException.class, () -> new AdminAccountDao(db).reserve(request));
        verify(tx, never()).create(any(), anyMap());
        when(member.exists()).thenReturn(false);
        assertThrows(InvalidRequestException.class, () -> new AdminAccountDao(db).reserve(request));
    }

    /** ทดสอบกรณี pendingReservationResumesSameUidButActiveReservationConflicts */
    @Test
    void pendingReservationResumesSameUidButActiveReservationConflicts() {
        when(index.exists()).thenReturn(true); when(index.getString("uid")).thenReturn("same-uid");
        when(index.getString("username")).thenReturn("member1"); when(index.getString("role")).thenReturn("MEMBER");
        when(index.getString("memberId")).thenReturn("member-1"); when(index.getString("state")).thenReturn("PROVISIONING");
        AdminRequestValidator.AccountCreate request = new AdminRequestValidator.AccountCreate("member1", "test123", UserRole.MEMBER, "member-1");
        assertEquals("same-uid", new AdminAccountDao(db).reserve(request).uid());
        when(index.getString("state")).thenReturn("ACTIVE");
        assertThrows(ConflictException.class, () -> new AdminAccountDao(db).reserve(request));
    }

    /** ทดสอบกรณี preparingProfileIsInactiveAndContainsNoPassword */
    @Test
    void preparingProfileIsInactiveAndContainsNoPassword() {
        when(index.exists()).thenReturn(true);
        when(index.get("uid")).thenReturn("uid"); when(index.get("username")).thenReturn("member1");
        when(index.get("role")).thenReturn("MEMBER"); when(index.get("memberId")).thenReturn("member-1");
        when(index.get("state")).thenReturn("PROVISIONING");
        new AdminAccountDao(db).prepare(new PendingAccount("uid", "member1", UserRole.MEMBER, "member-1"));
        verify(tx).create(eq(userRef), argThat((Map<String, Object> values) ->
                Boolean.FALSE.equals(values.get("active")) && Boolean.TRUE.equals(values.get("provisioning"))
                        && !values.containsKey("password") && !values.containsKey("temporaryPassword")));
    }

    /** ทดสอบกรณี memberPatchPreservesSeedsVersionAndCanClearNickname */
    @Test
    void memberPatchPreservesSeedsVersionAndCanClearNickname() {
        HashMap<String,Object> data = new HashMap<String, Object>(Map.of("gameName", "Player", "nickname", "Old", "active", true, "seedVersion", 7L));
        when(member.getData()).thenReturn(data);
        HashMap<String,Object> patch = new HashMap<String, Object>(); patch.put("nickname", null); patch.put("active", false);
        MemberSummary result = new AdminMemberDao(db).patch("member-1", AdminRequestValidator.memberPatch(patch));
        assertEquals(7, result.seedVersion()); assertFalse(result.active()); assertNull(result.nickname());
        verify(tx).update(eq(memberRef), argThat((Map<String, Object> values) -> !values.containsKey("seedVersion")
                && values.containsKey("nickname") && values.get("nickname") == null && Boolean.FALSE.equals(values.get("active"))));
    }
}
