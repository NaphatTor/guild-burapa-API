package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequests;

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

/** Regression for A5: the last active ADMIN cannot be demoted or deactivated, by anyone including that ADMIN. */
class AdminLastAdminTest {
    private Transaction tx;
    private DocumentReference userRef;
    private QuerySnapshot activeAdmins;
    private AdminAccountDao dao;

    @BeforeEach @SuppressWarnings("unchecked")
    void setup() throws Exception {
        com.google.cloud.firestore.Firestore db = mock(Firestore.class); tx = mock(Transaction.class);
        com.google.cloud.firestore.CollectionReference users = mock(CollectionReference.class); userRef = mock(DocumentReference.class);
        com.google.cloud.firestore.Query byRole = mock(Query.class); com.google.cloud.firestore.Query byRoleAndActive = mock(Query.class);
        activeAdmins = mock(QuerySnapshot.class);
        when(db.collection("users")).thenReturn(users);
        when(users.document("admin-1")).thenReturn(userRef);
        com.google.cloud.firestore.CollectionReference members = mock(CollectionReference.class); com.google.cloud.firestore.DocumentReference memberRef = mock(DocumentReference.class);
        com.google.cloud.firestore.DocumentSnapshot member = mock(DocumentSnapshot.class); when(member.exists()).thenReturn(true);
        when(db.collection("members")).thenReturn(members); when(members.document("m1")).thenReturn(memberRef);
        when(tx.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member));
        when(users.whereEqualTo("role", "ADMIN")).thenReturn(byRole);
        when(byRole.whereEqualTo("active", true)).thenReturn(byRoleAndActive);
        when(tx.get(byRoleAndActive)).thenReturn(ApiFutures.immediateFuture(activeAdmins));
        com.google.cloud.firestore.DocumentSnapshot activeProfile = profile("admin-1", "ADMIN", true);
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(activeProfile));
        when(db.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<Object> callback = invocation.getArgument(0);
            try { return ApiFutures.immediateFuture(callback.updateCallback(tx)); }
            catch (Exception exception) { return ApiFutures.immediateFailedFuture(exception); }
        });
        dao = new AdminAccountDao(db);
    }

    private static DocumentSnapshot profile(String uid, String role, boolean active) {
        com.google.cloud.firestore.DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(true); when(snapshot.getId()).thenReturn(uid);
        when(snapshot.getData()).thenReturn(Map.of("uid", uid, "username", "admin.one", "role", role, "active", active));
        return snapshot;
    }

    private void setAdmins(String... uids) {
        java.util.ArrayList<com.google.cloud.firestore.QueryDocumentSnapshot> documents = new java.util.ArrayList<QueryDocumentSnapshot>();
        for (String uid : uids) documents.add(adminDoc(uid));
        when(activeAdmins.getDocuments()).thenReturn(documents);
    }

    private static QueryDocumentSnapshot adminDoc(String uid) {
        com.google.cloud.firestore.QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class); when(snapshot.getId()).thenReturn(uid); return snapshot;
    }

    private static AdminRequests.AccountPatch patch(Map<String, Object> body) { return AdminRequests.accountPatch(body); }

    @Test
    void lastActiveAdminCannotBeDeactivatedOrDemoted() {
        setAdmins("admin-1");
        assertThrows(ConflictException.class, () -> dao.patch("admin-1", patch(Map.of("active", false))));
        assertThrows(ConflictException.class, () -> dao.patch("admin-1", patch(Map.of("role", "MEMBER", "memberId", "m1"))));
        verify(tx, never()).update(any(DocumentReference.class), anyMap());
    }

    @Test
    void anotherActiveAdminAllowsTheChange() {
        setAdmins("admin-1", "admin-2");
        assertFalse(dao.patch("admin-1", patch(Map.of("active", false))).active());
        verify(tx).update(eq(userRef), anyMap());
    }

    @Test
    void changesThatKeepAnActiveAdminNeverCountAdmins() {
        setAdmins("admin-1");
        dao.patch("admin-1", patch(Map.of("active", true)));            // no-op for the privilege
        verify(tx, never()).get(any(Query.class));
    }

    @Test
    void changingAnInactiveAdminOrAMemberIsUnaffected() {
        setAdmins();
        com.google.cloud.firestore.DocumentSnapshot inactiveProfile = profile("admin-1", "ADMIN", false);
        when(tx.get(userRef)).thenReturn(ApiFutures.immediateFuture(inactiveProfile));
        dao.patch("admin-1", patch(Map.of("role", "MEMBER", "memberId", "m1")));
        verify(tx, never()).get(any(Query.class));
    }
}
