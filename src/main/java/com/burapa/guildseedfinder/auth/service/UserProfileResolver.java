package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;

public interface UserProfileResolver {
    /** คืนโปรไฟล์ของ uid ที่ต้อง active อยู่ */
    UserProfile requireActive(String uid);
}
