package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.account.service.AdminAccountDao;
import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** One member can be held by one account only, whether the account is created or edited by an administrator. */
class AdminMemberUniquenessTest {
    private Transaction tx;
    private CollectionReference users;
    private DocumentReference userRef;
    private DocumentSnapshot member, index;
    private QuerySnapshot allUsers, holders;
    private AdminAccountDao dao;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach @SuppressWarnings("unchecked")
    void setup() throws Exception {
        Firestore db = mock(Firestore.class); tx = mock(Transaction.class);
        users = mock(CollectionReference.class); userRef = mock(DocumentReference.class);
        CollectionReference usernames = mock(CollectionReference.class), members = mock(CollectionReference.class);
        DocumentReference indexRef = mock(DocumentReference.class), memberRef = mock(DocumentReference.class);
        member = mock(DocumentSnapshot.class); index = mock(DocumentSnapshot.class);
        allUsers = mock(QuerySnapshot.class); holders = mock(QuerySnapshot.class);
        when(db.collection("users")).thenReturn(users); when(db.collection("usernames")).thenReturn(usernames);
        when(db.collection("members")).thenReturn(members);
        when(users.document("worker-1")).thenReturn(userRef); when(usernames.document("newbie")).thenReturn(indexRef);
        when(members.document("m1")).thenReturn(memberRef);
        when(tx.get(indexRef)).thenReturn(ApiFutures.immediateFuture(index));
        when(tx.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member)); when(member.exists()).thenReturn(true);
        when(tx.get(users)).thenReturn(ApiFutures.immediateFuture(allUsers));
        Query byMember = mock(Query.class);
        when(users.whereEqualTo("memberId", "m1")).thenReturn(byMember);
        when(tx.get(byMember)).thenReturn(ApiFutures.immediateFuture(holders));
        DocumentSnapshot profile = mock(DocumentSnapshot.class);
        when(profile.exists()).thenReturn(true); when(profile.getId()).thenReturn("worker-1");
        when(profile.getData()).thenReturn(Map.of("uid", "worker-1", "username", "worker.one", "role", "MEMBER", "memberId", "m0", "active", true));
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(profile));
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(call -> {
            Transaction.Function<Object> callback = call.getArgument(0);
            try { return ApiFutures.immediateFuture(callback.updateCallback(tx)); }
            catch (Exception error) { return ApiFutures.immediateFailedFuture(error); }
        });
        dao = new AdminAccountDao(db);
    }

    /**
     * ส่งผลจาก holder กลับให้ส่วนที่เรียกใช้
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @param memberId รหัสสมาชิก
     * @return ค่าชนิด QueryDocumentSnapshot
     */
    private static QueryDocumentSnapshot holder(String id, String memberId) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id); when(snapshot.getString("memberId")).thenReturn(memberId);
        return snapshot;
    }

    /** ทดสอบกรณี creatingAnAccountForAMemberAnotherAccountHoldsIsAConflict */
    @Test void creatingAnAccountForAMemberAnotherAccountHoldsIsAConflict() {
        QueryDocumentSnapshot existingHolder = holder("someone-else", "m1");
        when(allUsers.getDocuments()).thenReturn(List.of(existingHolder));
        AdminRequestValidator.AccountCreate request = new AdminRequestValidator.AccountCreate("newbie", "secret1", UserRole.MEMBER, "m1");
        assertThrows(ConflictException.class, () -> dao.reserve(request));
        verify(tx, never()).create(any(), anyMap());
    }

    /** ทดสอบกรณี creatingAnAccountForAFreeMemberStillWorks */
    @Test void creatingAnAccountForAFreeMemberStillWorks() {
        QueryDocumentSnapshot existingHolder = holder("someone-else", "m2");
        when(allUsers.getDocuments()).thenReturn(List.of(existingHolder));
        AdminRequestValidator.AccountCreate request = new AdminRequestValidator.AccountCreate("newbie", "secret1", UserRole.MEMBER, "m1");
        assertEquals("newbie", dao.reserve(request).username());
    }

    /** ทดสอบกรณี remappingAnAccountToAHeldMemberIsAConflict */
    @Test void remappingAnAccountToAHeldMemberIsAConflict() {
        QueryDocumentSnapshot existingHolder = holder("someone-else", "m1");
        when(holders.getDocuments()).thenReturn(List.of(existingHolder));
        AdminRequestValidator.AccountPatch patch = AdminRequestValidator.accountPatch(Map.of("memberId", "m1"));
        assertThrows(ConflictException.class, () -> dao.patch("worker-1", patch));
        verify(tx, never()).update(any(DocumentReference.class), anyMap());
    }

    /** ทดสอบกรณี remappingToAFreeMemberWorks */
    @Test void remappingToAFreeMemberWorks() {
        when(holders.getDocuments()).thenReturn(List.of());
        AdminRequestValidator.AccountPatch patch = AdminRequestValidator.accountPatch(Map.of("memberId", "m1"));
        assertEquals("m1", dao.patch("worker-1", patch).memberId());
    }
}
