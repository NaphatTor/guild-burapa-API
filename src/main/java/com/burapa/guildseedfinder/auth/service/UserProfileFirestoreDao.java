package com.burapa.guildseedfinder.auth.service;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;

import com.burapa.guildseedfinder.common.firebase.FirestoreDocumentIdValidator;
import com.burapa.guildseedfinder.common.firebase.FirestoreOperationSupport;
import com.google.cloud.firestore.Firestore;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import com.google.cloud.firestore.DocumentSnapshot;
import java.util.Map;

@Repository
public class UserProfileFirestoreDao {
    private final Firestore firestore;

    /**
     * รับ Firestore มาใช้อ่านข้อมูลผู้ใช้
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public UserProfileFirestoreDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * ค้นโปรไฟล์ผู้ใช้ตาม uid คืน empty ถ้าไม่พบหรือข้อมูลไม่ถูกต้อง
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return โปรไฟล์บัญชี ถ้าพบ หรือ Optional ว่าง
     */
    public Optional<UserProfile> findByUid(String uid) {
        if (uid == null || uid.isBlank() || uid.contains("/")) return Optional.empty();
        DocumentSnapshot document = FirestoreOperationSupport.await(firestore.collection("users").document(uid).get(), 5);
        if (!document.exists()) return Optional.empty();
        Map<String,Object> data = document.getData();
        if (data == null || !uid.equals(data.get("uid"))) return Optional.empty();
        if (!(data.get("username") instanceof String username)
                || !FirestoreDocumentIdValidator.isStoredUsername(username)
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
    }
}
