package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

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
import java.util.ArrayList;

/** Regression for A5: the last active ADMIN cannot be demoted or deactivated, by anyone including that ADMIN. */
class AdminLastAdminTest {
    private Transaction tx;
    private DocumentReference userRef;
    private QuerySnapshot activeAdmins;
    private Query byRoleAndActive;
    private Query byMember;
    private AdminAccountDao dao;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach @SuppressWarnings("unchecked")
    void setup() throws Exception {
        Firestore db = mock(Firestore.class); tx = mock(Transaction.class);
        CollectionReference users = mock(CollectionReference.class); userRef = mock(DocumentReference.class);
        Query byRole = mock(Query.class); byRoleAndActive = mock(Query.class);
        activeAdmins = mock(QuerySnapshot.class);
        when(db.collection("users")).thenReturn(users);
        when(users.document("admin-1")).thenReturn(userRef);
        CollectionReference members = mock(CollectionReference.class); DocumentReference memberRef = mock(DocumentReference.class);
        DocumentSnapshot member = mock(DocumentSnapshot.class); when(member.exists()).thenReturn(true);
        when(db.collection("members")).thenReturn(members); when(members.document("m1")).thenReturn(memberRef);
        when(tx.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member));
        when(users.whereEqualTo("role", "ADMIN")).thenReturn(byRole);
        when(byRole.whereEqualTo("active", true)).thenReturn(byRoleAndActive);
        when(tx.get(byRoleAndActive)).thenReturn(ApiFutures.immediateFuture(activeAdmins));
        // No other account holds member m1.
        byMember = mock(Query.class); QuerySnapshot noHolders = mock(QuerySnapshot.class);
        when(users.whereEqualTo("memberId", "m1")).thenReturn(byMember);
        when(tx.get(byMember)).thenReturn(ApiFutures.immediateFuture(noHolders)); when(noHolders.getDocuments()).thenReturn(List.of());
        DocumentSnapshot activeProfile = profile("admin-1", "ADMIN", true);
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(activeProfile));
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<Object> callback = invocation.getArgument(0);
            try { return ApiFutures.immediateFuture(callback.updateCallback(tx)); }
            catch (Exception exception) { return ApiFutures.immediateFailedFuture(exception); }
        });
        dao = new AdminAccountDao(db);
    }

    /**
     * ส่งผลจาก profile กลับให้ส่วนที่เรียกใช้
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param role บทบาทของบัญชี
     * @param active สถานะเปิดใช้งาน
     * @return ข้อมูลเอกสารที่อ่านจาก Firestore
     */
    private static DocumentSnapshot profile(String uid, String role, boolean active) {
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true); when(snapshot.getId()).thenReturn(uid);
        when(snapshot.getData()).thenReturn(Map.of("uid", uid, "username", "admin.one", "role", role, "active", active));
        return snapshot;
    }

    /**
     * ตั้งค่าค่าในส่วน Admins
     *
     * @param uids ค่า uids ชนิด String[] ที่เมธอดรับมา
     */
    private void setAdmins(String... uids) {
        ArrayList<QueryDocumentSnapshot> documents = new ArrayList<QueryDocumentSnapshot>();
        for (String uid : uids) documents.add(adminDoc(uid));
        when(activeAdmins.getDocuments()).thenReturn(documents);
    }

    /**
     * ส่งผลจาก adminDoc กลับให้ส่วนที่เรียกใช้
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ค่าชนิด QueryDocumentSnapshot
     */
    private static QueryDocumentSnapshot adminDoc(String uid) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class); when(snapshot.getId()).thenReturn(uid); return snapshot;
    }

    /**
     * เรียก AdminRequestValidator.accountPatch แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด AdminRequestValidator.AccountPatch
     */
    private static AdminRequestValidator.AccountPatch patch(Map<String, Object> body) { return AdminRequestValidator.accountPatch(body); }

    /** ทดสอบกรณี lastActiveAdminCannotBeDeactivatedOrDemoted */
    @Test
    void lastActiveAdminCannotBeDeactivatedOrDemoted() {
        setAdmins("admin-1");
        assertThrows(ConflictException.class, () -> dao.patch("admin-1", patch(Map.of("active", false))));
        assertThrows(ConflictException.class, () -> dao.patch("admin-1", patch(Map.of("role", "MEMBER", "memberId", "m1"))));
        verify(tx, never()).update(any(DocumentReference.class), anyMap());
    }

    /** ทดสอบกรณี anotherActiveAdminAllowsTheChange */
    @Test
    void anotherActiveAdminAllowsTheChange() {
        setAdmins("admin-1", "admin-2");
        assertFalse(dao.patch("admin-1", patch(Map.of("active", false))).active());
        verify(tx).update(eq(userRef), anyMap());
    }

    /** ทดสอบกรณี changesThatKeepAnActiveAdminNeverCountAdmins */
    @Test
    void changesThatKeepAnActiveAdminNeverCountAdmins() {
        setAdmins("admin-1");
        dao.patch("admin-1", patch(Map.of("active", true)));            // no-op for the privilege
        verify(tx, never()).get(any(Query.class));
    }

    /** ทดสอบกรณี changingAnInactiveAdminOrAMemberIsUnaffected */
    @Test
    void changingAnInactiveAdminOrAMemberIsUnaffected() {
        setAdmins();
        DocumentSnapshot inactiveProfile = profile("admin-1", "ADMIN", false);
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(inactiveProfile));
        var updated = dao.patch("admin-1", patch(Map.of("role", "MEMBER", "memberId", "m1")));
        assertEquals("m1", updated.memberId());
        verify(tx).get(byMember);
        verify(tx, never()).get(byRoleAndActive);
    }
}
