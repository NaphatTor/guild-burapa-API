package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.SeedOwnership;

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

class InventoryDaoTest {
    @Test
    void parsesTheMembersMap() {
        java.util.Optional<Map<String,List<String>>> parsed = InventoryDao.parse(Map.of("m1", List.of("f1", "f2"), "m2", List.of()));
        assertEquals(Map.of("m1", List.of("f1", "f2"), "m2", List.of()), parsed.orElseThrow());
    }

    @Test
    void rejectsAnUnexpectedShape() {
        assertTrue(InventoryDao.parse(null).isEmpty());
        assertTrue(InventoryDao.parse(List.of("m1")).isEmpty());
        assertTrue(InventoryDao.parse(Map.of("m1", "f1")).isEmpty());
        assertTrue(InventoryDao.parse(Map.of("m1", List.of(1L))).isEmpty());
        assertTrue(InventoryDao.parse(Map.of("m1", List.of(" "))).isEmpty());
    }

    @Test
    void aCompleteSummaryIsOneReadAndNoTransaction() throws Exception {
        Firestore firestore = summary(true, Map.of("m1", List.of("f1"), "m2", List.of("f1", "f2")));
        List<com.burapa.guildseedfinder.inventory.Model.SeedOwnership> owners = new InventoryDao(firestore).listOwnership();
        assertEquals(List.of(new SeedOwnership("m1", "f1"), new SeedOwnership("m2", "f1"), new SeedOwnership("m2", "f2")), owners);
        verify(firestore, never()).runTransaction(any(Transaction.Function.class));
    }

    @Test
    void anIncompleteSummaryIsRebuilt() throws Exception {
        Firestore firestore = summary(false, Map.of());
        when(firestore.runTransaction(any(Transaction.Function.class)))
                .thenReturn(ApiFutures.immediateFuture(Map.of("m1", List.of("f9"))));
        assertEquals(List.of(new SeedOwnership("m1", "f9")), new InventoryDao(firestore).listOwnership());
        verify(firestore).runTransaction(any(Transaction.Function.class));
    }

    private static Firestore summary(boolean complete, Map<String, List<String>> members) {
        Firestore firestore = mock(Firestore.class);
        CollectionReference collection = mock(CollectionReference.class);
        DocumentReference reference = mock(DocumentReference.class);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(firestore.collection(InventorySummary.COLLECTION)).thenReturn(collection);
        when(collection.document(InventorySummary.DOCUMENT)).thenReturn(reference);
        when(reference.get()).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(snapshot.exists()).thenReturn(true);
        when(snapshot.getBoolean("complete")).thenReturn(complete);
        when(snapshot.get("members")).thenReturn(members);
        return firestore;
    }
}
