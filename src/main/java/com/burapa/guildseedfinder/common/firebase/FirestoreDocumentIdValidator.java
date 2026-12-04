package com.burapa.guildseedfinder.common.firebase;

import java.util.regex.Pattern;

/** กฎชื่อเอกสาร Firestore ที่ regex ของเราไม่ครอบ: ห้ามเป็น "." หรือ ".." และห้ามตรงรูปแบบสงวน __.*__ พร้อมรูปแบบ id ที่ระบบนี้ยอมรับ */
public final class FirestoreDocumentIdValidator {
    private static final Pattern USERNAME = Pattern.compile("[a-z0-9._-]{3,50}");
    private static final Pattern STORED_USERNAME = Pattern.compile("[A-Za-z0-9._-]{3,50}");
    private static final Pattern MEMBER_ID = Pattern.compile("[A-Za-z0-9._-]{1,1500}");
    private static final Pattern FLOWER_ID = Pattern.compile("[A-Za-z0-9_-]{1,1500}");

    /** utility class ไม่ให้สร้าง instance */
    private FirestoreDocumentIdValidator() {}

    /**
     * true เมื่อ id ไม่ใช่ชื่อที่ Firestore ปฏิเสธด้วยกฎสงวน (ยังไม่ตรวจชุดอักขระหรือความยาว ให้ regex เดิมทำ)
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean usable(String id) {
        if (id == null || id.isEmpty() || id.equals(".") || id.equals("..")) return false;
        return !(id.length() >= 4 && id.startsWith("__") && id.endsWith("__"));
    }

    /**
     * true เมื่อเป็นชื่อผู้ใช้รูปแบบมาตรฐานที่ API รับ (ตัวพิมพ์เล็ก 3-50 ตัว และใช้เป็นชื่อเอกสารได้)
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean isUsername(String value) {
        return value != null && USERNAME.matcher(value).matches() && usable(value);
    }

    /**
     * true เมื่อเป็นชื่อผู้ใช้ที่เก็บอยู่ในโปรไฟล์ (รับตัวพิมพ์ใหญ่ด้วย เพราะโปรไฟล์เก่าที่สร้างด้วยมืออาจมี)
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean isStoredUsername(String value) {
        return value != null && STORED_USERNAME.matcher(value).matches();
    }

    /**
     * true เมื่อเป็น memberId ที่ใช้ได้
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean isMemberId(String value) {
        return value != null && MEMBER_ID.matcher(value).matches() && usable(value);
    }

    /**
     * true เมื่อเป็น flowerId ที่ใช้ได้ (id ดอกไม้เป็น Base64 URL-safe จึงไม่มีจุด)
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean isFlowerId(String value) {
        return value != null && FLOWER_ID.matcher(value).matches() && usable(value);
    }
}
