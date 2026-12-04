package com.burapa.guildseedfinder.flower.service;

import com.burapa.guildseedfinder.flower.Model.FlowerSummary;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.firebase.FirestoreOperationSupport;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@Repository
public class FlowerDao {
    private final Firestore firestore;

    /**
     * สร้าง DAO โดยรับ Firestore เข้ามาใช้
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public FlowerDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * อ่านดอกไม้ที่ active จาก Firestore (timeout 5 วินาที) ถ้าล้มเหลวจะโยน DataUnavailableException
     *
     * @return รายการข้อมูลสรุปดอกไม้
     */
    public List<FlowerSummary> listActive() {
        return FirestoreOperationSupport.await(firestore.collection("flowers").whereEqualTo("active", true).get(), 5)
                .getDocuments().stream().map(document -> map(document, true)).toList();
    }

    /**
     * อ่านดอกไม้ทุกชนิดรวมที่ปิดใช้งาน ใช้แสดงชื่อดอกไม้ที่สมาชิกถืออยู่ก่อนถูกปิด
     *
     * @return รายการข้อมูลสรุปดอกไม้
     */
    public List<FlowerSummary> listAll() {
        return FirestoreOperationSupport.await(firestore.collection("flowers").get(), 5)
                .getDocuments().stream().map(document -> map(document, false)).toList();
    }

    /**
     * สร้างเอกสารดอกไม้ใหม่ใน transaction ถ้ามี id นี้อยู่แล้วจะโยน ConflictException
     *
     * @param name ชื่อที่จะนำไปใช้
     * @param normalizedName ค่า normalizedName ชนิด String ที่เมธอดรับมา
     * @param flowerId รหัสดอกไม้
     * @param createdByUid ค่า createdByUid ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลสรุปดอกไม้
     */
    public FlowerSummary create(String name, String normalizedName, String flowerId, String createdByUid) {
        DocumentReference reference = firestore.collection("flowers").document(flowerId);
        return FirestoreOperationSupport.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(reference).get();
            if (existing.exists()) throw new ConflictException();
            transaction.create(reference, Map.of(
                    "name", name, "normalizedName", normalizedName, "active", true,
                    "createdByUid", createdByUid, "createdAt", FieldValue.serverTimestamp(),
                    "updatedAt", FieldValue.serverTimestamp()));
            return new FlowerSummary(flowerId, name, normalizedName, true);
        }), 10);
    }

    /**
     * Re-enables a flower that exists with active=false (same deterministic id as its normalized name). Returns empty when the
     * document is missing or already active, so callers keep the 409 for those cases. Existing member seed links are untouched.
     * @param name ชื่อที่จะนำไปใช้
     * @param normalizedName ค่า normalizedName ชนิด String ที่เมธอดรับมา
     * @param flowerId รหัสดอกไม้
     * @return ข้อมูลสรุปดอกไม้ ถ้าพบ หรือ Optional ว่าง
     */
    public Optional<FlowerSummary> reactivateInactive(String name, String normalizedName, String flowerId) {
        DocumentReference reference = firestore.collection("flowers").document(flowerId);
        return Optional.ofNullable(FirestoreOperationSupport.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot existing = transaction.get(reference).get();
            if (!existing.exists() || !Boolean.FALSE.equals(existing.getBoolean("active"))) return null;
            transaction.update(reference, Map.of("active", true, "name", name, "updatedAt", FieldValue.serverTimestamp()));
            return new FlowerSummary(flowerId, name, normalizedName, true);
        }), 10));
    }

    /**
     * แปลงเอกสาร Firestore เป็น FlowerSummary และตรวจข้อมูลว่าครบ (requireActive = ต้อง active ด้วย)
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @param requireActive ค่า requireActive ชนิด boolean ที่เมธอดรับมา
     * @return ข้อมูลสรุปดอกไม้
     */
    private static FlowerSummary map(DocumentSnapshot document, boolean requireActive) {
        Map<String,Object> data = document.getData();
        if (data == null || !(data.get("name") instanceof String name) || name.isBlank()
                || !(data.get("normalizedName") instanceof String normalizedName) || normalizedName.isBlank()
                || !(data.get("active") instanceof Boolean active) || (requireActive && !active)) {
            throw new DataUnavailableException();
        }
        return new FlowerSummary(document.getId(), name, normalizedName, active);
    }
}
