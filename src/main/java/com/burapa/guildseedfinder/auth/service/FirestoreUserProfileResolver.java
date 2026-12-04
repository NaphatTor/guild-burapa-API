package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
public class FirestoreUserProfileResolver implements UserProfileResolver {
    private final UserProfileFirestoreDao users;

    /**
     * รับ UserProfileFirestoreDao สำหรับค้นโปรไฟล์
     *
     * @param users ตัวช่วย UserProfileFirestoreDao ที่เมธอดนี้เรียกใช้
     */
    public FirestoreUserProfileResolver(UserProfileFirestoreDao users) { this.users = users; }

    /**
     * หาโปรไฟล์ตาม uid ถ้าไม่พบหรือไม่ active โยน AccessDeniedException
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return โปรไฟล์บัญชี
     */
    @Override
    public UserProfile requireActive(String uid) {
        UserProfile profile = users.findByUid(uid).orElseThrow(() -> new AccessDeniedException("User profile is missing or invalid."));
        if (!profile.active()) throw new AccessDeniedException("User account is inactive.");
        return profile;
    }
}
