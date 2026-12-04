package com.burapa.guildseedfinder.common.firebase;

/** อีเมลภายในที่ใช้แทนชื่อผู้ใช้กับ Firebase Auth (โดเมนต้องตรงกับ internalEmailDomain ฝั่งหน้าเว็บ) */
public final class InternalEmail {
    /** โดเมนของโปรเจกต์ Burapa ที่ FirebaseProperties ล็อกไว้ */
    public static final String DOMAIN = "burapa-ed6dd.firebaseapp.com";

    /** utility class ไม่ให้สร้าง instance */
    private InternalEmail() {}

    /**
     * อีเมลภายในของชื่อผู้ใช้
     *
     * @param username ชื่อผู้ใช้สำหรับเข้าสู่ระบบ
     * @return ข้อความ
     */
    public static String of(String username) { return username + "@" + DOMAIN; }
}
