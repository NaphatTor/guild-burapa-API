package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.SeedInventory;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.inventory.service.InventorySummary;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class SeedDao {
    private final Firestore firestore;

    /** สร้าง DAO โดยรับ Firestore เข้ามาใช้ */
    public SeedDao(Firestore firestore) { this.firestore = firestore; }

    /** โหลดเมล็ดพันธุ์ของสมาชิกและ seedVersion ใน transaction เดียว */
    public SeedInventory load(String memberId) {
        DocumentReference memberRef = firestore.collection("members").document(memberId);
        try {
            return firestore.runTransaction(transaction -> {
                long version = activeVersion(transaction.get(memberRef).get());
                List<com.google.cloud.firestore.QueryDocumentSnapshot> documents = transaction.get(memberRef.collection("seeds")).get().getDocuments();
                List<String> flowerIds = documents.stream().map(DocumentSnapshot::getId).sorted().toList();
                return new SeedInventory(memberId, version, flowerIds);
            }).get(15, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            throw mappedFailure(exception);
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /** บันทึกเมล็ดพันธุ์ใน transaction โดยเช็ค version ก่อน (optimistic lock) ถ้าไม่ตรงโยน ConflictException */
    public SeedInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
        DocumentReference memberRef = firestore.collection("members").document(memberId);
        CollectionReference seeds = memberRef.collection("seeds");
        try {
            return firestore.runTransaction(transaction -> {
                long version = activeVersion(transaction.get(memberRef).get());
                if (version != expectedVersion) throw new ConflictException();
                List<com.google.cloud.firestore.QueryDocumentSnapshot> currentDocuments = transaction.get(seeds).get().getDocuments();
                Set<String> current = new HashSet<>();
                for (com.google.cloud.firestore.QueryDocumentSnapshot document : currentDocuments) current.add(document.getId());
                Set<String> desired = new HashSet<>(flowerIds);
                // ตรวจเฉพาะดอกที่เพิ่มใหม่: ดอกที่ถืออยู่แล้วแต่ภายหลังถูกปิดใช้งานต้องไม่ทำให้บันทึกทั้งชุดไม่ได้
                Set<String> added = new HashSet<>(desired);
                added.removeAll(current);
                requireActiveFlowers(transaction, added);
                if (current.equals(desired)) return new SeedInventory(memberId, version, flowerIds.stream().sorted().toList());
                for (String flowerId : current) if (!desired.contains(flowerId))
                    transaction.delete(seeds.document(flowerId));
                for (String flowerId : desired) if (!current.contains(flowerId))
                    transaction.create(seeds.document(flowerId), Map.of(
                            "flowerId", flowerId, "createdAt", FieldValue.serverTimestamp()));
                InventorySummary.recordMember(transaction, firestore, memberId, desired);
                transaction.update(memberRef, Map.of("seedVersion", version + 1,
                        "updatedAt", FieldValue.serverTimestamp()));
                return new SeedInventory(memberId, version + 1, flowerIds.stream().sorted().toList());
            }).get(20, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            throw mappedFailure(exception);
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /** One batched transactional read for every newly added flower instead of up to 400 sequential round trips. */
    private void requireActiveFlowers(com.google.cloud.firestore.Transaction transaction, Set<String> flowerIds)
            throws InterruptedException, ExecutionException {
        if (flowerIds.isEmpty()) return;
        CollectionReference flowers = firestore.collection("flowers");
        DocumentReference[] references = flowerIds.stream().map(flowers::document).toArray(DocumentReference[]::new);
        for (DocumentSnapshot flower : transaction.getAll(references).get())
            if (!flower.exists() || !Boolean.TRUE.equals(flower.getBoolean("active"))) throw new InvalidRequestException();
    }

    /** ตรวจว่าสมาชิก active อยู่และอ่านค่า seedVersion ที่ถูกต้องออกมา */
    private static long activeVersion(DocumentSnapshot document) {
        if (!document.exists() || !Boolean.TRUE.equals(document.getBoolean("active")))
            throw new ResourceNotFoundException();
        Object rawVersion = document.get("seedVersion");
        if (!(rawVersion instanceof Number version) || version.longValue() < 0
                || version.doubleValue() != version.longValue()) throw new DataUnavailableException();
        return version.longValue();
    }

    /** แปลง ExecutionException เป็น exception ของระบบที่รู้จัก ถ้าไม่รู้จักใช้ DataUnavailableException */
    private static RuntimeException mappedFailure(ExecutionException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConflictException conflict) return conflict;
            if (cause instanceof ResourceNotFoundException missing) return missing;
            if (cause instanceof InvalidRequestException invalid) return invalid;
            if (cause instanceof DataUnavailableException unavailable) return unavailable;
        }
        return new DataUnavailableException();
    }
}
