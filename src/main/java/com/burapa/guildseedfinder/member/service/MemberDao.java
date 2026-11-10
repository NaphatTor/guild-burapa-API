package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.MemberSummary;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class MemberDao {
    private final Firestore firestore;

    /** สร้าง DAO โดยรับ Firestore เข้ามาใช้ */
    public MemberDao(Firestore firestore) { this.firestore = firestore; }

    /** อ่านสมาชิกที่ active จาก Firestore (timeout 5 วินาที) ถ้าล้มเหลวจะโยน DataUnavailableException */
    public List<MemberSummary> listActive() {
        try {
            return firestore.collection("members").whereEqualTo("active", true).get().get(5, TimeUnit.SECONDS)
                    .getDocuments().stream().map(MemberDao::map).toList();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }

    /** แปลงเอกสาร Firestore เป็น MemberSummary และตรวจความถูกต้องของข้อมูลแต่ละ field */
    private static MemberSummary map(DocumentSnapshot document) {
        java.util.Map<String,Object> data = document.getData();
        if (data == null || !(data.get("gameName") instanceof String gameName)
                || gameName.isBlank() || gameName.codePointCount(0, gameName.length()) > 100
                || !(data.get("active") instanceof Boolean active) || !active
                || !(data.get("seedVersion") instanceof Number version)
                || version.longValue() < 0 || version.doubleValue() != version.longValue()) {
            throw new DataUnavailableException();
        }
        Object nickname = data.get("nickname");
        if (nickname != null && (!(nickname instanceof String) || ((String) nickname).codePointCount(0, ((String) nickname).length()) > 100))
            throw new DataUnavailableException();
        return new MemberSummary(document.getId(), gameName, (String) nickname, true, version.longValue());
    }
}
