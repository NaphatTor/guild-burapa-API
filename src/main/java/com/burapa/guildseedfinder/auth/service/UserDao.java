package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Repository
public class UserDao {
    private final Firestore firestore;

    /** รับ Firestore มาใช้อ่านข้อมูลผู้ใช้ */
    public UserDao(Firestore firestore) { this.firestore = firestore; }

    /** ค้นโปรไฟล์ผู้ใช้ตาม uid คืน empty ถ้าไม่พบหรือข้อมูลไม่ถูกต้อง */
    public Optional<UserProfile> findByUid(String uid) {
        if (uid == null || uid.isBlank() || uid.contains("/")) return Optional.empty();
        try {
            com.google.cloud.firestore.DocumentSnapshot document = firestore.collection("users").document(uid).get().get(5, TimeUnit.SECONDS);
            if (!document.exists()) return Optional.empty();
            java.util.Map<String,Object> data = document.getData();
            if (data == null || !uid.equals(data.get("uid"))) return Optional.empty();
            if (!(data.get("username") instanceof String username)
                    || !username.matches("[A-Za-z0-9._-]{3,50}")
                    || !(data.get("role") instanceof String roleName)
                    || !(data.get("active") instanceof Boolean active)) return Optional.empty();
            UserRole role;
            try { role = UserRole.valueOf(roleName); }
            catch (IllegalArgumentException exception) { return Optional.empty(); }
            Object rawMemberId = data.get("memberId");
            if (rawMemberId != null && !(rawMemberId instanceof String)) return Optional.empty();
            String memberId = (String) rawMemberId;
            if (role == UserRole.MEMBER && (memberId == null || memberId.isBlank())) return Optional.empty();
            return Optional.of(new UserProfile(uid, username, role, memberId, active));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new DataUnavailableException();
        } catch (ExecutionException | TimeoutException exception) {
            throw new DataUnavailableException();
        }
    }
}
