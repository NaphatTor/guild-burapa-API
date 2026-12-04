package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.Transaction;

import java.util.Locale;
import java.util.Objects;

/**
 * กติกา "หนึ่งชื่อผู้ใช้ / หนึ่งสมาชิก ต่อหนึ่งบัญชี" ที่ทุกทางสร้างหรือแก้บัญชีต้องใช้ร่วมกัน
 * ต้องเรียกใน transaction ก่อนการเขียนใด ๆ
 */
public final class UsernameAndMemberUniqueness {
    /** utility class ไม่ให้สร้าง instance */
    private UsernameAndMemberUniqueness() {}

    /**
     * ตรวจว่าชื่อผู้ใช้และ memberId ยังไม่มีบัญชีอื่นถืออยู่ (อย่างใดอย่างหนึ่งเป็น null ได้ = ไม่ตรวจอย่างนั้น)
     * อ่านบัญชีทั้งชุดเพื่อครอบคลุมโปรไฟล์เก่าที่สร้างด้วยมือก่อนมีดัชนี usernames (ชื่อเทียบแบบตัดช่องว่างและไม่สนตัวพิมพ์)
     * exceptUid คือบัญชีที่กำลังแก้อยู่เอง ไม่นับว่าซ้ำ
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     * @param username ชื่อผู้ใช้สำหรับเข้าสู่ระบบ
     * @param memberId รหัสสมาชิก
     * @param exceptUid ค่า exceptUid ชนิด String ที่เมธอดรับมา
     */
    public static void requireUnclaimed(Transaction transaction, Firestore firestore, String username, String memberId,
                                        String exceptUid) throws Exception {
        if (username == null && memberId == null) return;
        for (QueryDocumentSnapshot user : transaction.get(firestore.collection("users")).get().getDocuments()) {
            if (exceptUid != null && exceptUid.equals(user.getId())) continue;
            String otherName = user.getString("username");
            if (memberId != null && memberId.equals(user.getString("memberId"))) throw new ConflictException();
            if (username != null && otherName != null && username.equals(otherName.trim().toLowerCase(Locale.ROOT)))
                throw new ConflictException();
        }
    }

    /**
     * ตรวจเฉพาะ memberId ด้วย query ตรง ๆ ไม่ต้องอ่านทั้งชุด ใช้ตอนแก้บัญชีที่มีอยู่แล้ว
     *
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     * @param memberId รหัสสมาชิก
     * @param exceptUid ค่า exceptUid ชนิด String ที่เมธอดรับมา
     */
    public static void requireMemberUnclaimed(Transaction transaction, Firestore firestore, String memberId, String exceptUid)
            throws Exception {
        if (memberId == null) return;
        for (QueryDocumentSnapshot user : transaction.get(firestore.collection("users").whereEqualTo("memberId", memberId)).get()
                .getDocuments()) {
            if (!Objects.equals(user.getId(), exceptUid)) throw new ConflictException();
        }
    }
}
