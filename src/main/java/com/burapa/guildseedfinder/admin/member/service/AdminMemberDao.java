package com.burapa.guildseedfinder.admin.member.service;

import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;
import com.burapa.guildseedfinder.admin.common.AdminFirestoreOperations;
import com.burapa.guildseedfinder.admin.common.AdminPermissionCheck;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.UUID;
import com.google.cloud.firestore.DocumentReference;
import java.util.Map;

@Repository
public class AdminMemberDao {
    private final Firestore firestore;

    /**
     * รับ Firestore มาใช้อ่านและเขียนข้อมูลสมาชิก
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public AdminMemberDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * สร้างเอกสารสมาชิกใหม่ด้วย id แบบสุ่ม โดยตั้ง seedVersion เป็น 0
     *
     * @param request ค่า request ชนิด AdminRequestValidator.MemberCreate ที่เมธอดรับมา
     * @return ข้อมูลสรุปของสมาชิก
     */
    public MemberSummary create(AdminRequestValidator.MemberCreate request) {
        String memberId = UUID.randomUUID().toString();
        HashMap<String,Object> values = new HashMap<String, Object>();
        values.put("gameName", request.gameName());
        values.put("nickname", request.nickname());
        values.put("active", request.active());
        values.put("seedVersion", 0L);
        values.put("createdAt", FieldValue.serverTimestamp());
        values.put("updatedAt", FieldValue.serverTimestamp());
        AdminFirestoreOperations.await(firestore.collection("members").document(memberId).create(values));
        return new MemberSummary(memberId, request.gameName(), request.nickname(), request.active(), 0);
    }

    /**
     * แก้ชื่อเกม ชื่อเล่น และสถานะ active ของสมาชิกใน transaction โดยไม่แตะ seedVersion
     *
     * @param memberId รหัสสมาชิก
     * @param request ค่า request ชนิด AdminRequestValidator.MemberPatch ที่เมธอดรับมา
     * @return ข้อมูลสรุปของสมาชิก
     */
    public MemberSummary patch(String memberId, AdminRequestValidator.MemberPatch request) {
        DocumentReference reference = firestore.collection("members").document(memberId);
        return AdminFirestoreOperations.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot document = transaction.get(reference).get();
            MemberSummary current = summary(document);
            String gameName = request.gameName() == null ? current.gameName() : request.gameName();
            String nickname = request.nicknamePresent() ? request.nickname() : current.nickname();
            boolean active = request.active() == null ? current.active() : request.active();
            HashMap<String,Object> values = new HashMap<String, Object>();
            values.put("gameName", gameName);
            values.put("nickname", nickname);
            values.put("active", active);
            values.put("updatedAt", FieldValue.serverTimestamp());
            // Seed version and seed documents are never overwritten by member administration.
            transaction.update(reference, values);
            return new MemberSummary(memberId, gameName, nickname, active, current.seedVersion());
        }));
    }

    /**
     * แปลงเอกสาร Firestore เป็น MemberSummary พร้อมตรวจข้อมูล ถ้าผิดปกติโยน DataUnavailable
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return ข้อมูลสรุปของสมาชิก
     */
    private static MemberSummary summary(DocumentSnapshot document) {
        if (!document.exists()) throw new ResourceNotFoundException();
        Map<String,Object> data = document.getData();
        if (data == null || !(data.get("gameName") instanceof String name) || name.isBlank() || name.codePointCount(0, name.length()) > 100
                || !(data.get("active") instanceof Boolean active)
                || !(data.get("seedVersion") instanceof Number version) || version.longValue() < 0
                || version.doubleValue() != version.longValue()) throw new DataUnavailableException();
        Object nickname = data.get("nickname");
        if (nickname != null && (!(nickname instanceof String text) || text.codePointCount(0, text.length()) > 100))
            throw new DataUnavailableException();
        return new MemberSummary(document.getId(), name, (String) nickname, active, version.longValue());
    }
}
