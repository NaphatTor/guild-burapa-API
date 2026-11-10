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
 * ใช้ได้ก็ต่อเมื่อ complete = true ซึ่งตั้งโดยการสร้างใหม่จากข้อมูลจริง (InventoryDao.rebuild) เท่านั้น
 */
public final class InventorySummary {
    public static final String COLLECTION = "inventorySummary";
    public static final String DOCUMENT = "current";

    private InventorySummary() {}

    public static DocumentReference reference(Firestore firestore) {
        return firestore.collection(COLLECTION).document(DOCUMENT);
    }

    /**
     * เขียนรายการดอกไม้ของสมาชิกคนเดียวลงสรุป ต้องเรียกใน transaction เดียวกับที่บันทึกคลัง
     * merge จะแทนเฉพาะ members.{memberId} ไม่แตะของคนอื่นและไม่แตะ complete
     */
    public static void recordMember(Transaction transaction, Firestore firestore, String memberId, Collection<String> flowerIds) {
        transaction.set(reference(firestore), Map.of(
                "members", Map.of(memberId, flowerIds.stream().sorted().toList()),
                "updatedAt", FieldValue.serverTimestamp()), SetOptions.merge());
    }

    /** ใช้เมื่อมีการเขียนคลังโดยไม่ผ่าน SeedDao (เช่น migration) ให้สรุปถูกสร้างใหม่ในการอ่านครั้งถัดไป */
    public static void markStale(Transaction transaction, Firestore firestore) {
        transaction.set(reference(firestore), Map.of("complete", false,
                "updatedAt", FieldValue.serverTimestamp()), SetOptions.merge());
    }
}
