package com.burapa.guildseedfinder.inventory.service;

import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.SetOptions;
import com.google.cloud.firestore.Transaction;

import java.util.Collection;
import java.util.Map;

/**
 * document สรุปว่าสมาชิกแต่ละคนมีดอกไม้อะไร: inventorySummary/current
 * รูปแบบ: { members: { memberId: [flowerId, ...] }, complete: true, updatedAt, rebuiltAt }
 * หน้า "ดอกไม้ในกิลด์" อ่าน document นี้ครั้งเดียว แทนการเปิดคลังของทุกคน
 * ใช้ได้ก็ต่อเมื่อ complete = true ซึ่งตั้งโดยการสร้างใหม่จากข้อมูลจริง (GuildFlowerInventoryFirestoreDao.rebuild) เท่านั้น
 */
public final class GuildFlowerInventoryFirestoreSummary {
    public static final String COLLECTION = "inventorySummary";
    public static final String DOCUMENT = "current";

    /** สร้าง GuildFlowerInventoryFirestoreSummary และเตรียมค่าที่คลาสนี้ใช้ */
    private GuildFlowerInventoryFirestoreSummary() {}

    /**
     * เรียก firestore.collection แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     * @return ตำแหน่งเอกสารใน Firestore
     */
    public static DocumentReference reference(Firestore firestore) {
        return firestore.collection(COLLECTION).document(DOCUMENT);
    }

    /**
     * เขียนรายการดอกไม้ของสมาชิกคนเดียวลงสรุป ต้องเรียกใน transaction เดียวกับที่บันทึกคลัง
     * merge จะแทนเฉพาะ members.{memberId} ไม่แตะของคนอื่นและไม่แตะ complete
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     * @param memberId รหัสสมาชิก
     * @param flowerIds รายการรหัสดอกไม้
     */
    public static void recordMember(Transaction transaction, Firestore firestore, String memberId, Collection<String> flowerIds) {
        transaction.set(reference(firestore), Map.of(
                "members", Map.of(memberId, flowerIds.stream().sorted().toList()),
                "updatedAt", FieldValue.serverTimestamp()), SetOptions.merge());
    }

    /**
     * ใช้เมื่อมีการเขียนคลังโดยไม่ผ่าน MemberFlowerInventoryFirestoreDao (เช่น migration) ให้สรุปถูกสร้างใหม่ในการอ่านครั้งถัดไป
     *
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public static void markStale(Transaction transaction, Firestore firestore) {
        transaction.set(reference(firestore), Map.of("complete", false,
                "updatedAt", FieldValue.serverTimestamp()), SetOptions.merge());
    }
}
