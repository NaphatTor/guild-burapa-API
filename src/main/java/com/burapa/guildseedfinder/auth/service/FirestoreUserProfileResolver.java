package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

@Service
public class FirestoreUserProfileResolver implements UserProfileResolver {
    private final UserDao users;

    /** รับ UserDao สำหรับค้นโปรไฟล์ */
    public FirestoreUserProfileResolver(UserDao users) { this.users = users; }

    /** หาโปรไฟล์ตาม uid ถ้าไม่พบหรือไม่ active โยน AccessDeniedException */
    @Override
    public UserProfile requireActive(String uid) {
        com.burapa.guildseedfinder.auth.Model.UserProfile profile = users.findByUid(uid).orElseThrow(() -> new AccessDeniedException("User profile is missing or invalid."));
        if (!profile.active()) throw new AccessDeniedException("User account is inactive.");
        return profile;
    }
}
