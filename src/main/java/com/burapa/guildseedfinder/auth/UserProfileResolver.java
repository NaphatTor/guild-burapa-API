package com.burapa.guildseedfinder.auth;

public interface UserProfileResolver {
    /** คืนโปรไฟล์ของ uid ที่ต้อง active อยู่ */
    UserProfile requireActive(String uid);
}
