package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.firebase.FirestoreOperationSupport;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.inventory.service.GuildFlowerInventoryFirestoreSummary;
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
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.Transaction;

@Repository
public class MemberFlowerInventoryFirestoreDao {
    private final Firestore firestore;

    /**
     * สร้าง DAO โดยรับ Firestore เข้ามาใช้
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public MemberFlowerInventoryFirestoreDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * โหลดเมล็ดพันธุ์ของสมาชิกและ seedVersion ใน transaction เดียว
     *
     * @param memberId รหัสสมาชิก
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    public MemberFlowerInventory load(String memberId) {
        DocumentReference memberRef = firestore.collection("members").document(memberId);
        return FirestoreOperationSupport.await(firestore.runTransaction(transaction -> {
            long version = activeVersion(transaction.get(memberRef).get());
            List<QueryDocumentSnapshot> documents = transaction.get(memberRef.collection("seeds")).get().getDocuments();
            List<String> flowerIds = documents.stream().map(DocumentSnapshot::getId).sorted().toList();
            return new MemberFlowerInventory(memberId, version, flowerIds);
        }), 15);
    }

    /**
     * บันทึกเมล็ดพันธุ์ใน transaction โดยเช็ค version ก่อน (optimistic lock) ถ้าไม่ตรงโยน ConflictException
     *
     * @param memberId รหัสสมาชิก
     * @param expectedVersion เลขเวอร์ชันที่หน้าเว็บอ่านมาก่อนเริ่มแก้ไข
     * @param flowerIds รายการรหัสดอกไม้
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    public MemberFlowerInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
        DocumentReference memberRef = firestore.collection("members").document(memberId);
        CollectionReference seeds = memberRef.collection("seeds");
        return FirestoreOperationSupport.await(firestore.runTransaction(transaction -> {
            long version = activeVersion(transaction.get(memberRef).get());
            if (version != expectedVersion) throw new ConflictException();
            List<QueryDocumentSnapshot> currentDocuments = transaction.get(seeds).get().getDocuments();
            Set<String> current = new HashSet<>();
            for (QueryDocumentSnapshot document : currentDocuments) current.add(document.getId());
            Set<String> desired = new HashSet<>(flowerIds);
            // ตรวจเฉพาะดอกที่เพิ่มใหม่: ดอกที่ถืออยู่แล้วแต่ภายหลังถูกปิดใช้งานต้องไม่ทำให้บันทึกทั้งชุดไม่ได้
            Set<String> added = new HashSet<>(desired);
            added.removeAll(current);
            requireActiveFlowers(transaction, added);
            if (current.equals(desired)) return new MemberFlowerInventory(memberId, version, flowerIds.stream().sorted().toList());
            for (String flowerId : current) if (!desired.contains(flowerId))
                transaction.delete(seeds.document(flowerId));
            for (String flowerId : desired) if (!current.contains(flowerId))
                transaction.create(seeds.document(flowerId), Map.of(
                        "flowerId", flowerId, "createdAt", FieldValue.serverTimestamp()));
            GuildFlowerInventoryFirestoreSummary.recordMember(transaction, firestore, memberId, desired);
            transaction.update(memberRef, Map.of("seedVersion", version + 1,
                    "updatedAt", FieldValue.serverTimestamp()));
            return new MemberFlowerInventory(memberId, version + 1, flowerIds.stream().sorted().toList());
        }), 20);
    }

    /**
     * One batched transactional read for every newly added flower instead of up to 400 sequential round trips.
     *
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param flowerIds รายการรหัสดอกไม้
     */
    private void requireActiveFlowers(Transaction transaction, Set<String> flowerIds)
            throws Exception {
        if (flowerIds.isEmpty()) return;
        CollectionReference flowers = firestore.collection("flowers");
        DocumentReference[] references = flowerIds.stream().map(flowers::document).toArray(DocumentReference[]::new);
        for (DocumentSnapshot flower : transaction.getAll(references).get())
            if (!flower.exists() || !Boolean.TRUE.equals(flower.getBoolean("active"))) throw new InvalidRequestException();
    }

    /**
     * ตรวจว่าสมาชิก active อยู่และอ่านค่า seedVersion ที่ถูกต้องออกมา
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return จำนวนเต็ม
     */
    private static long activeVersion(DocumentSnapshot document) {
        if (!document.exists() || !Boolean.TRUE.equals(document.getBoolean("active")))
            throw new ResourceNotFoundException();
        Object rawVersion = document.get("seedVersion");
        if (!(rawVersion instanceof Number version) || version.longValue() < 0
                || version.doubleValue() != version.longValue()) throw new DataUnavailableException();
        return version.longValue();
    }
}
