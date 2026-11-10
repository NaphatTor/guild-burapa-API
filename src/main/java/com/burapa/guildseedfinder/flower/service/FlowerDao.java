package com.burapa.guildseedfinder.flower.service;

import com.burapa.guildseedfinder.flower.Model.FlowerSummary;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class FlowerDao {
    private final Firestore firestore;

    /** สร้าง DAO โดยรับ Firestore เข้ามาใช้ */
    public FlowerDao(Firestore firestore) { this.firestore = firestore; }

    /** อ่านดอกไม้ที่ active จาก Firestore (timeout 5 วินาที) ถ้าล้มเหลวจะโยน DataUnavailableException */
    public List<FlowerSummary> listActive() {
        try {
            return firestore.collection("flowers").whereEqualTo("active", true).get().get(5, TimeUnit.SECONDS)
                    .getDocuments().stream().map(FlowerDao::map).toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /** สร้างเอกสารดอกไม้ใหม่ใน transaction ถ้ามี id นี้อยู่แล้วจะโยน ConflictException */
    public FlowerSummary create(String name, String normalizedName, String flowerId, String createdByUid) {
        com.google.cloud.firestore.DocumentReference reference = firestore.collection("flowers").document(flowerId);
        try {
            return firestore.runTransaction(transaction -> {
                DocumentSnapshot existing = transaction.get(reference).get();
                if (existing.exists()) throw new ConflictException();
                transaction.create(reference, Map.of(
                        "name", name, "normalizedName", normalizedName, "active", true,
                        "createdByUid", createdByUid, "createdAt", FieldValue.serverTimestamp(),
                        "updatedAt", FieldValue.serverTimestamp()));
                return new FlowerSummary(flowerId, name, normalizedName, true);
            }).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException exception) {
            if (exception.getCause() instanceof ConflictException conflict) throw conflict;
            throw new DataUnavailableException();
        } catch (TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /**
     * Re-enables a flower that exists with active=false (same deterministic id as its normalized name). Returns empty when the
     * document is missing or already active, so callers keep the 409 for those cases. Existing member seed links are untouched.
     */
    public Optional<FlowerSummary> reactivateInactive(String name, String normalizedName, String flowerId) {
        com.google.cloud.firestore.DocumentReference reference = firestore.collection("flowers").document(flowerId);
        try {
            return Optional.ofNullable(firestore.runTransaction(transaction -> {
                DocumentSnapshot existing = transaction.get(reference).get();
                if (!existing.exists() || !Boolean.FALSE.equals(existing.getBoolean("active"))) return null;
                transaction.update(reference, Map.of("active", true, "name", name, "updatedAt", FieldValue.serverTimestamp()));
                return new FlowerSummary(flowerId, name, normalizedName, true);
            }).get(10, TimeUnit.SECONDS));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /** แปลงเอกสาร Firestore เป็น FlowerSummary และตรวจข้อมูลว่าครบและ active */
    private static FlowerSummary map(DocumentSnapshot document) {
        Map<String,Object> data = document.getData();
        if (data == null || !(data.get("name") instanceof String name) || name.isBlank()
                || !(data.get("normalizedName") instanceof String normalizedName) || normalizedName.isBlank()
                || !(data.get("active") instanceof Boolean active) || !active) {
            throw new DataUnavailableException();
        }
        return new FlowerSummary(document.getId(), name, normalizedName, true);
    }
}
