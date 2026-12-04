package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;

public interface UserProfileResolver {
    /**
     * คืนโปรไฟล์ของ uid ที่ต้อง active อยู่
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return โปรไฟล์บัญชี
     */
    UserProfile requireActive(String uid);
}
