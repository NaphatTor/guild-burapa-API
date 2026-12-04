package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.MemberFlowerOwnership;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.firebase.FirestoreOperationSupport;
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
import com.google.cloud.firestore.DocumentReference;

@Repository
public class GuildFlowerInventoryFirestoreDao {
    private static final Logger LOG = LoggerFactory.getLogger(GuildFlowerInventoryFirestoreDao.class);
    private final Firestore firestore;

    /**
     * สร้าง DAO โดยรับ Firestore เข้ามาใช้
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public GuildFlowerInventoryFirestoreDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * คืนว่าใครมีดอกไม้อะไร จาก document สรุป (อ่าน 1 ครั้ง)
     * ถ้ายังไม่มีสรุปที่สมบูรณ์ จะสร้างใหม่จากคลังของสมาชิกทุกคนก่อน แล้วคืนผลนั้น
     * มีทั้งสมาชิกที่ active และไม่ active ผู้เรียกต้องกรองเอง
     * @return รายการค่าชนิด MemberFlowerOwnership
     */
    public List<MemberFlowerOwnership> listOwnership() {
        Map<String, List<String>> members = readComplete().orElseGet(this::rebuild);
        ArrayList<MemberFlowerOwnership> result = new ArrayList<MemberFlowerOwnership>();
        members.forEach((memberId, flowerIds) -> flowerIds.forEach(flowerId -> result.add(new MemberFlowerOwnership(memberId, flowerId))));
        return result;
    }

    /**
     * อ่านสรุป คืนค่าว่างถ้ายังไม่มี ยังไม่สมบูรณ์ หรือรูปแบบผิด
     *
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, List<String>>} ถ้าพบ หรือ Optional ว่าง
     */
    Optional<Map<String, List<String>>> readComplete() {
        DocumentSnapshot document = FirestoreOperationSupport.await(GuildFlowerInventoryFirestoreSummary.reference(firestore).get(), 10);
        if (!document.exists() || !Boolean.TRUE.equals(document.getBoolean("complete"))) return Optional.empty();
        Optional<Map<String, List<String>>> parsed = parse(document.get("members"));
        if (parsed.isEmpty()) LOG.warn("inventorySummary/current has an unexpected shape; rebuilding it from seeds.");
        return parsed;
    }

    /**
     * สร้างสรุปใหม่จากคลังจริงของสมาชิกทุกคน (รวมคนที่ไม่ active เผื่อถูกเปิดใช้อีกครั้ง)
     * ทำใน transaction เดียว ถ้ามีคนบันทึกคลังระหว่างนั้น Firestore จะให้ฝั่งใดฝั่งหนึ่งลองใหม่ สรุปจึงไม่หลุดจากของจริง
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, List<String>>}
     */
    Map<String, List<String>> rebuild() {
        DocumentReference reference = GuildFlowerInventoryFirestoreSummary.reference(firestore);
        return FirestoreOperationSupport.await(firestore.runTransaction(transaction -> {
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

    /**
     * ตรวจรูปแบบ members: { memberId: [flowerId, ...] }
     *
     * @param raw ค่า raw ชนิด Object ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, List<String>>} ถ้าพบ หรือ Optional ว่าง
     */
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
}
