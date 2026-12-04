package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.MemberFlowerOwnership;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import java.util.Optional;

class GuildFlowerInventoryFirestoreDaoTest {
    /** ทดสอบกรณี parsesTheMembersMap */
    @Test
    void parsesTheMembersMap() {
        Optional<Map<String,List<String>>> parsed = GuildFlowerInventoryFirestoreDao.parse(Map.of("m1", List.of("f1", "f2"), "m2", List.of()));
        assertEquals(Map.of("m1", List.of("f1", "f2"), "m2", List.of()), parsed.orElseThrow());
    }

    /** ทดสอบกรณี rejectsAnUnexpectedShape */
    @Test
    void rejectsAnUnexpectedShape() {
        assertTrue(GuildFlowerInventoryFirestoreDao.parse(null).isEmpty());
        assertTrue(GuildFlowerInventoryFirestoreDao.parse(List.of("m1")).isEmpty());
        assertTrue(GuildFlowerInventoryFirestoreDao.parse(Map.of("m1", "f1")).isEmpty());
        assertTrue(GuildFlowerInventoryFirestoreDao.parse(Map.of("m1", List.of(1L))).isEmpty());
        assertTrue(GuildFlowerInventoryFirestoreDao.parse(Map.of("m1", List.of(" "))).isEmpty());
    }

    /** ทดสอบกรณี aCompleteSummaryIsOneReadAndNoTransaction */
    @Test
    void aCompleteSummaryIsOneReadAndNoTransaction() throws Exception {
        Firestore firestore = summary(true, Map.of("m1", List.of("f1"), "m2", List.of("f1", "f2")));
        List<MemberFlowerOwnership> owners = new GuildFlowerInventoryFirestoreDao(firestore).listOwnership();
        assertEquals(List.of(new MemberFlowerOwnership("m1", "f1"), new MemberFlowerOwnership("m2", "f1"), new MemberFlowerOwnership("m2", "f2")), owners);
        verify(firestore, never()).runTransaction(any(Transaction.Function.class));
    }

    /** ทดสอบกรณี anIncompleteSummaryIsRebuilt */
    @Test
    void anIncompleteSummaryIsRebuilt() throws Exception {
        Firestore firestore = summary(false, Map.of());
        when(firestore.runTransaction(any(Transaction.Function.class)))
                .thenReturn(ApiFutures.immediateFuture(Map.of("m1", List.of("f9"))));
        assertEquals(List.of(new MemberFlowerOwnership("m1", "f9")), new GuildFlowerInventoryFirestoreDao(firestore).listOwnership());
        verify(firestore).runTransaction(any(Transaction.Function.class));
    }

    /**
     * ส่งผลจาก summary กลับให้ส่วนที่เรียกใช้
     *
     * @param complete ค่า complete ชนิด boolean ที่เมธอดรับมา
     * @param members ค่า members ชนิด {@code Map<String, List<String>>} ที่เมธอดรับมา
     * @return ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    private static Firestore summary(boolean complete, Map<String, List<String>> members) {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference reference = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(firestore.collection(GuildFlowerInventoryFirestoreSummary.COLLECTION)).thenReturn(collection);
        when(collection.document(GuildFlowerInventoryFirestoreSummary.DOCUMENT)).thenReturn(reference);
        when(reference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getBoolean("complete")).thenReturn(complete);
        when(snapshot.get("members")).thenReturn(members);
        return firestore;
    }
}
