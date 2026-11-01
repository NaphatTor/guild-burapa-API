package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.MemberSummary;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.HashMap;
import java.util.UUID;

@Repository
public class AdminMemberDao {
    private final Firestore firestore;

    /** รับ Firestore มาใช้อ่านและเขียนข้อมูลสมาชิก */
    public AdminMemberDao(Firestore firestore) { this.firestore = firestore; }

    /** สร้างเอกสารสมาชิกใหม่ด้วย id แบบสุ่ม โดยตั้ง seedVersion เป็น 0 */
    MemberSummary create(AdminRequests.MemberCreate request) {
        String memberId = UUID.randomUUID().toString();
        var values = new HashMap<String, Object>();
        values.put("gameName", request.gameName());
        values.put("nickname", request.nickname());
        values.put("active", request.active());
        values.put("seedVersion", 0L);
        values.put("createdAt", FieldValue.serverTimestamp());
        values.put("updatedAt", FieldValue.serverTimestamp());
        AdminFirestore.await(firestore.collection("members").document(memberId).create(values));
        return new MemberSummary(memberId, request.gameName(), request.nickname(), request.active(), 0);
    }

    /** แก้ชื่อเกม ชื่อเล่น และสถานะ active ของสมาชิกใน transaction โดยไม่แตะ seedVersion */
    MemberSummary patch(String memberId, AdminRequests.MemberPatch request) {
        var reference = firestore.collection("members").document(memberId);
        return AdminFirestore.await(firestore.runTransaction(transaction -> {
            var document = transaction.get(reference).get();
            MemberSummary current = summary(document);
            String gameName = request.gameName() == null ? current.gameName() : request.gameName();
            String nickname = request.nicknamePresent() ? request.nickname() : current.nickname();
            boolean active = request.active() == null ? current.active() : request.active();
            var values = new HashMap<String, Object>();
            values.put("gameName", gameName);
            values.put("nickname", nickname);
            values.put("active", active);
            values.put("updatedAt", FieldValue.serverTimestamp());
            // Seed version and seed documents are never overwritten by member administration.
            transaction.update(reference, values);
            return new MemberSummary(memberId, gameName, nickname, active, current.seedVersion());
        }));
    }

    /** แปลงเอกสาร Firestore เป็น MemberSummary พร้อมตรวจข้อมูล ถ้าผิดปกติโยน DataUnavailable */
    private static MemberSummary summary(DocumentSnapshot document) {
        if (!document.exists()) throw new ResourceNotFoundException();
        var data = document.getData();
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
