package com.burapa.guildseedfinder.common.firebase;

/** กฎชื่อเอกสาร Firestore ที่ regex ของเราไม่ครอบ: ห้ามเป็น "." หรือ ".." และห้ามตรงรูปแบบสงวน __.*__ */
public final class DocumentIds {
    /** utility class ไม่ให้สร้าง instance */
    private DocumentIds() {}

    /** true เมื่อ id ไม่ใช่ชื่อที่ Firestore ปฏิเสธด้วยกฎสงวน (ยังไม่ตรวจชุดอักขระหรือความยาว ให้ regex เดิมทำ) */
    public static boolean usable(String id) {
        if (id == null || id.isEmpty() || id.equals(".") || id.equals("..")) return false;
        return !(id.length() >= 4 && id.startsWith("__") && id.endsWith("__"));
    }
}
