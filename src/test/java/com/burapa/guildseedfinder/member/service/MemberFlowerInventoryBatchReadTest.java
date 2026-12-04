package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.SetOptions;
import java.util.Map;

/** Regression for A2: flower validation in a seed save is one batched read, not one sequential read per flower. */
class MemberFlowerInventoryBatchReadTest {
    private final Firestore firestore = mock(Firestore.class);
    private final Transaction transaction = mock(Transaction.class);
    private final DocumentReference memberRef = mock(DocumentReference.class);
    private final CollectionReference flowers = mock(CollectionReference.class);
    private final CollectionReference seeds = mock(CollectionReference.class);
    private final DocumentReference summaryRef = mock(DocumentReference.class);

    /** สร้าง MemberFlowerInventoryBatchReadTest และเตรียมค่าที่คลาสนี้ใช้ */
    @SuppressWarnings("unchecked")
    MemberFlowerInventoryBatchReadTest() throws Exception {
        CollectionReference members = mock(CollectionReference.class);
        when(firestore.collection("members")).thenReturn(members);
        when(members.document("m1")).thenReturn(memberRef);
        when(memberRef.collection("seeds")).thenReturn(seeds);
        when(firestore.collection("flowers")).thenReturn(flowers);
        CollectionReference summaries = mock(CollectionReference.class);
        when(firestore.collection("inventorySummary")).thenReturn(summaries);
        when(summaries.document("current")).thenReturn(summaryRef);
        DocumentSnapshot member = mock(DocumentSnapshot.class);
        when(member.exists()).thenReturn(true);
        when(member.getBoolean("active")).thenReturn(true);
        when(member.get("seedVersion")).thenReturn(4L);
        when(transaction.get(memberRef)).thenReturn(ApiFutures.immediateFuture(member));
        QuerySnapshot current = mock(QuerySnapshot.class);
        when(current.getDocuments()).thenReturn(List.of());
        when(transaction.get(seeds)).thenReturn(ApiFutures.immediateFuture(current));
        when(seeds.document(any(String.class))).thenReturn(mock(DocumentReference.class));
        when(firestore.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
    }

    /**
     * ส่งผลจาก flower กลับให้ส่วนที่เรียกใช้
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @param exists ค่า exists ชนิด boolean ที่เมธอดรับมา
     * @param active สถานะเปิดใช้งาน
     * @return ข้อมูลเอกสารที่อ่านจาก Firestore
     */
    private DocumentSnapshot flower(String id, boolean exists, Boolean active) {
        DocumentReference reference = mock(DocumentReference.class);
        when(flowers.document(id)).thenReturn(reference);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(exists);
        when(snapshot.getBoolean("active")).thenReturn(active);
        return snapshot;
    }

    /**
     * จัดการงานใน batch
     *
     * @param snapshots ข้อมูล snapshots ชนิด DocumentSnapshot[]
     */
    @SuppressWarnings("unchecked")
    private void batch(DocumentSnapshot... snapshots) throws Exception {
        when(transaction.getAll(any(DocumentReference[].class))).thenReturn(ApiFutures.immediateFuture(List.of(snapshots)));
    }

    /** ทดสอบกรณี validatesEveryFlowerWithOneBatchedRead */
    @Test
    void validatesEveryFlowerWithOneBatchedRead() throws Exception {
        ArrayList<String> ids = new ArrayList<String>();
        ArrayList<DocumentSnapshot> snapshots = new ArrayList<DocumentSnapshot>();
        for (int i = 0; i < 400; i++) { ids.add("f" + i); snapshots.add(flower("f" + i, true, true)); }
        batch(snapshots.toArray(DocumentSnapshot[]::new));

        MemberFlowerInventory result = new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, ids);

        assertEquals(5, result.seedVersion());
        assertEquals(400, result.flowerIds().size());
        verify(transaction, times(1)).getAll(any(DocumentReference[].class));
        for (String id : ids) verify(flowers).document(id);
        verify(transaction, never()).get(flowers.document("f0")); // no per-flower single read
        verify(transaction).update(eq(memberRef), any());
        verify(transaction).set(eq(summaryRef), any(Map.class), any(SetOptions.class));
    }

    /** ทดสอบกรณี rejectsMissingOrInactiveFlowerBeforeAnyWrite */
    @Test
    void rejectsMissingOrInactiveFlowerBeforeAnyWrite() throws Exception {
        batch(flower("ok", true, true), flower("old", true, false));
        assertThrows(InvalidRequestException.class, () -> new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, List.of("ok", "old")));
        verify(transaction, never()).create(any(DocumentReference.class), any());
        verify(transaction, never()).update(any(DocumentReference.class), any());

        batch(flower("gone", false, null));
        assertThrows(InvalidRequestException.class, () -> new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, List.of("gone")));
    }

    /** ทดสอบกรณี keepsAFlowerSwitchedOffAfterItWasSavedButRejectsAddingOne */
    @Test
    void keepsAFlowerSwitchedOffAfterItWasSavedButRejectsAddingOne() throws Exception {
        QueryDocumentSnapshot kept = mock(QueryDocumentSnapshot.class);
        when(kept.getId()).thenReturn("old");
        QuerySnapshot current = mock(QuerySnapshot.class);
        when(current.getDocuments()).thenReturn(List.of(kept));
        when(transaction.get(seeds)).thenReturn(ApiFutures.immediateFuture(current));
        batch(flower("new", true, true));

        MemberFlowerInventory result = new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, List.of("old", "new"));

        assertEquals(5, result.seedVersion());
        verify(flowers, never()).document("old"); // only the added flower is validated
        verify(flowers).document("new");

        batch(flower("off", true, false));
        assertThrows(InvalidRequestException.class, () -> new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, List.of("old", "off")));
    }

    /** ทดสอบกรณี emptyListNeedsNoFlowerReadAndStillBumpsOnlyWhenChanged */
    @Test
    void emptyListNeedsNoFlowerReadAndStillBumpsOnlyWhenChanged() throws Exception {
        MemberFlowerInventory result = new MemberFlowerInventoryFirestoreDao(firestore).save("m1", 4, List.of());
        assertEquals(4, result.seedVersion());
        verify(transaction, never()).getAll(any(DocumentReference[].class));
        verify(transaction, never()).set(any(DocumentReference.class), any(Map.class), any(SetOptions.class));
    }
}
