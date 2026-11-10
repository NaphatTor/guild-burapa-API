package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.SeedOwnership;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class InventoryDao {
    private static final Logger LOG = LoggerFactory.getLogger(InventoryDao.class);
    private final Firestore firestore;

    /** สร้าง DAO โดยรับ Firestore เข้ามาใช้ */
    public InventoryDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * คืนว่าใครมีดอกไม้อะไร จาก document สรุป (อ่าน 1 ครั้ง)
     * ถ้ายังไม่มีสรุปที่สมบูรณ์ จะสร้างใหม่จากคลังของสมาชิกทุกคนก่อน แล้วคืนผลนั้น
     * มีทั้งสมาชิกที่ active และไม่ active ผู้เรียกต้องกรองเอง
     */
    public List<SeedOwnership> listOwnership() {
        Map<String, List<String>> members = readComplete().orElseGet(this::rebuild);
        ArrayList<com.burapa.guildseedfinder.inventory.Model.SeedOwnership> result = new ArrayList<SeedOwnership>();
        members.forEach((memberId, flowerIds) -> flowerIds.forEach(flowerId -> result.add(new SeedOwnership(memberId, flowerId))));
        return result;
    }

    /** อ่านสรุป คืนค่าว่างถ้ายังไม่มี ยังไม่สมบูรณ์ หรือรูปแบบผิด */
    Optional<Map<String, List<String>>> readComplete() {
        DocumentSnapshot document = await(InventorySummary.reference(firestore).get(), 10);
        if (!document.exists() || !Boolean.TRUE.equals(document.getBoolean("complete"))) return Optional.empty();
        Optional<Map<String, List<String>>> parsed = parse(document.get("members"));
        if (parsed.isEmpty()) LOG.warn("inventorySummary/current has an unexpected shape; rebuilding it from seeds.");
        return parsed;
    }

    /**
     * สร้างสรุปใหม่จากคลังจริงของสมาชิกทุกคน (รวมคนที่ไม่ active เผื่อถูกเปิดใช้อีกครั้ง)
     * ทำใน transaction เดียว ถ้ามีคนบันทึกคลังระหว่างนั้น Firestore จะให้ฝั่งใดฝั่งหนึ่งลองใหม่ สรุปจึงไม่หลุดจากของจริง
     */
    Map<String, List<String>> rebuild() {
        com.google.cloud.firestore.DocumentReference reference = InventorySummary.reference(firestore);
        return await(firestore.runTransaction(transaction -> {
            Map<String, List<String>> members = new TreeMap<>();
            for (DocumentSnapshot member : transaction.get(firestore.collection("members")).get().getDocuments()) {
                ArrayList<String> flowerIds = new ArrayList<String>();
                for (DocumentSnapshot seed : transaction.get(member.getReference().collection("seeds")).get().getDocuments()) {
                    if (!seed.getId().equals(seed.getString("flowerId"))) throw new DataUnavailableException();
                    flowerIds.add(seed.getId());
                }
                flowerIds.sort(null);
                members.put(member.getId(), List.copyOf(flowerIds));
            }
            transaction.set(reference, Map.of("members", members, "complete", true,
                    "rebuiltAt", FieldValue.serverTimestamp(), "updatedAt", FieldValue.serverTimestamp()));
            return members;
        }), 60);
    }

    /** ตรวจรูปแบบ members: { memberId: [flowerId, ...] } */
    static Optional<Map<String, List<String>>> parse(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return Optional.empty();
        Map<String, List<String>> result = new TreeMap<>();
        for (Map.Entry<?,?> entry : map.entrySet()) {
            if (!(entry.getKey() instanceof String memberId) || !(entry.getValue() instanceof List<?> list)) return Optional.empty();
            ArrayList<String> flowerIds = new ArrayList<String>();
            for (Object item : list) {
                if (!(item instanceof String flowerId) || flowerId.isBlank()) return Optional.empty();
                flowerIds.add(flowerId);
            }
            result.put(memberId, List.copyOf(flowerIds));
        }
        return Optional.of(result);
    }

    private static <T> T await(com.google.api.core.ApiFuture<T> future, int seconds) {
        try {
            return future.get(seconds, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }
}
