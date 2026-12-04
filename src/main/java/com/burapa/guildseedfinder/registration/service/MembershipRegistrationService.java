package com.burapa.guildseedfinder.registration.service;

import com.burapa.guildseedfinder.admin.common.AdminPermissionCheck;
import com.burapa.guildseedfinder.admin.common.AdminFirestoreOperations;
import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.auth.service.UsernameAndMemberUniqueness;
import com.burapa.guildseedfinder.common.error.*;
import com.burapa.guildseedfinder.common.firebase.FirestoreDocumentIdValidator;
import com.burapa.guildseedfinder.common.firebase.InternalEmail;
import com.google.cloud.firestore.*;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.*;
import com.google.firebase.auth.AuthErrorCode;
import com.google.firebase.auth.UserRecord;

@Service
public class MembershipRegistrationService {
    public record Registration(String uid, String gameName, String email, String status, String username) {}
    private final Firestore db;
    private final FirebaseAuth auth;

    /**
     * สร้าง MembershipRegistrationService และเตรียมค่าที่คลาสนี้ใช้
     *
     * @param db ตัวเชื่อมต่อฐานข้อมูล Firestore ที่ส่งเข้าเมธอด
     * @param auth ตัวเชื่อมต่อ Firebase Authentication สำหรับอ่านและจัดการบัญชี
     */
    public MembershipRegistrationService(Firestore db, FirebaseAuth auth) { this.db = db; this.auth = auth; }

    /**
     * อ่านคำขอสมัครของบัญชี ถ้ายังไม่มีคำขอให้ดูว่าบัญชีเริ่มสมัครได้หรือถูกบล็อก
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ข้อมูลคำขอสมัครและสถานะ
     */
    public Registration status(String uid) {
        String email = googleEmail(uid);
        DocumentSnapshot doc = AdminFirestoreOperations.await(db.collection("registrations").document(uid).get());
        if (doc.exists()) return read(doc);
        boolean hasProfile = AdminFirestoreOperations.await(db.collection("users").document(uid).get()).exists();
        return new Registration(uid, "", email, hasProfile ? "BLOCKED" : "NEW", null);
    }

    /**
     * ตรวจข้อมูลสมัคร จองชื่อผู้ใช้ และเปลี่ยนสถานะเป็นรออนุมัติเมื่อผูกบัญชีเรียบร้อย
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param body ข้อมูลที่รับมา ได้แก่ ชื่อในเกม (gameName) และชื่อผู้ใช้ (username)
     * @return ข้อมูลคำขอสมัครและสถานะ
     */
    public Registration submit(String uid, Map<String, Object> body) {
        UserRecord account = googleAccount(uid);
        String email = googleEmail(account);
        if (body == null || !body.keySet().equals(Set.of("gameName", "username"))
                || !(body.get("gameName") instanceof String name) || name.trim().isEmpty()
                || name.trim().length() > 100 || name.chars().anyMatch(Character::isISOControl)
                || !(body.get("username") instanceof String))
            throw new InvalidRequestException();
        String gameName = ((String) body.get("gameName")).trim();
        String username = ((String) body.get("username")).trim().toLowerCase(Locale.ROOT);
        if (!FirestoreDocumentIdValidator.isUsername(username)) throw new InvalidRequestException();
        DocumentReference ref = db.collection("registrations").document(uid);
        DocumentReference indexRef = db.collection("usernames").document(username);
        Registration registration = AdminFirestoreOperations.await(db.runTransaction(tx -> {
            DocumentSnapshot user = tx.get(db.collection("users").document(uid)).get();
            DocumentSnapshot existing = tx.get(ref).get();
            // Existing, disabled and provisioning profiles must never re-register to regain access.
            if (user.exists()) throw new ConflictException();
            if (existing.exists()) {
                Registration stored = read(existing);
                if (stored.username() != null && (!username.equals(stored.username()) || !gameName.equals(stored.gameName())))
                    throw new ConflictException();
                return stored; // Retries never reset a password or reopen a rejected request.
            }
            DocumentSnapshot index = tx.get(indexRef).get();
            if (index.exists()) throw new ConflictException();
            UsernameAndMemberUniqueness.requireUnclaimed(tx, db, username, null, null);
            tx.create(indexRef, Map.of("uid", uid, "username", username, "state", "REGISTRATION", "createdAt", FieldValue.serverTimestamp()));
            tx.create(ref, Map.of("uid", uid, "gameName", gameName, "email", email, "username", username,
                    "status", "SETUP", "createdAt", FieldValue.serverTimestamp()));
            return new Registration(uid, gameName, email, "SETUP", username);
        }));
        // Passwords never pass through this API. Firebase must confirm that the credential
        // was linked to this same Google UID before an admin can see/approve the request.
        if (!"SETUP".equals(registration.status()) || !passwordReady(account, username)) return registration;
        return AdminFirestoreOperations.await(db.runTransaction(tx -> {
            DocumentSnapshot user = tx.get(db.collection("users").document(uid)).get();
            DocumentSnapshot request = tx.get(ref).get();
            DocumentSnapshot index = tx.get(indexRef).get();
            if (user.exists() || !request.exists() || !username.equals(request.getString("username"))
                    || !gameName.equals(request.getString("gameName"))) throw new ConflictException();
            if (!"SETUP".equals(request.getString("status"))) return read(request);
            if (!uid.equals(index.getString("uid")) || !"REGISTRATION".equals(index.getString("state"))) throw new ConflictException();
            tx.update(ref, Map.of("status", "PENDING", "updatedAt", FieldValue.serverTimestamp()));
            return new Registration(uid, gameName, email, "PENDING", username);
        }));
    }

    /**
     * ให้แอดมินอ่านรายการคำขอที่รอตรวจจาก Firestore
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @return รายการข้อมูลคำขอสมัครและสถานะ
     */
    public List<Registration> pending(UserProfile actor) {
        AdminPermissionCheck.require(actor);
        return AdminFirestoreOperations.await(db.collection("registrations").whereEqualTo("status", "PENDING")
                .limit(100).get()).getDocuments().stream().map(MembershipRegistrationService::read).toList();
    }

    /**
     * ปฏิเสธคำขอที่รออนุมัติและจัดการคืนชื่อผู้ใช้ที่จองไว้
     *
     * @param actor โปรไฟล์แอดมินที่สั่งทำรายการ
     * @param uid รหัสบัญชีผู้สมัครใน Firebase
     */
    public void reject(UserProfile actor, String uid) {
        AdminPermissionCheck.require(actor); AdminRequestValidator.uid(uid);
        DocumentReference ref = db.collection("registrations").document(uid);
        String released = AdminFirestoreOperations.await(db.runTransaction(tx -> {
            DocumentSnapshot doc = tx.get(ref).get();
            if (!doc.exists()) throw new ResourceNotFoundException();
            String status = doc.getString("status");
            if (!"REJECTED".equals(status) && !"PENDING".equals(status)) throw new ConflictException();
            // Read the reservation before any write. A rejected applicant never gets the name back, so free it for others.
            String chosen = doc.getString("username");
            DocumentReference indexRef = chosen == null ? null : db.collection("usernames").document(chosen);
            DocumentSnapshot index = indexRef == null ? null : tx.get(indexRef).get();
            if ("PENDING".equals(status))
                tx.update(ref, Map.of("status", "REJECTED", "reviewedBy", actor.uid(), "updatedAt", FieldValue.serverTimestamp()));
            if (index != null && index.exists() && uid.equals(index.getString("uid")) && "REGISTRATION".equals(index.getString("state"))) {
                tx.delete(indexRef);
                return chosen;
            }
            return null;
        }));
        if (released != null) unlinkPassword(uid);
    }

    /**
     * ถอดรหัสผ่านที่ผู้สมัครผูกไว้ เพื่อให้อีเมลภายในของชื่อที่ปล่อยแล้วถูกใช้ซ้ำได้ ทำแบบพยายามเต็มที่ ล้มเหลวไม่กระทบผลปฏิเสธ
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     */
    private void unlinkPassword(String uid) {
        try {
            auth.updateUser(new UserRecord.UpdateRequest(uid).setProvidersToUnlink(List.of("password")));
        } catch (FirebaseAuthException | RuntimeException ignored) {
            // The username stays reusable in Firestore; a leftover Auth email only makes that one name fail at setup.
        }
    }

    /**
     * ตรวจคำขอและผูกบัญชีผู้สมัครเข้ากับสมาชิกที่แอดมินเลือก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param body ข้อมูลที่รับมา ได้แก่ ชื่อผู้ใช้ (username) และรหัสสมาชิก (memberId) ที่จะผูกกับบัญชี
     * @return โปรไฟล์บัญชี
     */
    public UserProfile approve(UserProfile actor, String uid, Map<String, Object> body) {
        AdminPermissionCheck.require(actor); AdminRequestValidator.uid(uid);
        if (body == null || !body.keySet().equals(Set.of("username", "memberId"))
                || !(body.get("username") instanceof String rawUsername) || !(body.get("memberId") instanceof String rawMemberId))
            throw new InvalidRequestException();
        String username = rawUsername.trim().toLowerCase(Locale.ROOT);
        if (!FirestoreDocumentIdValidator.isUsername(username)) throw new InvalidRequestException();
        String memberId = AdminRequestValidator.memberId(rawMemberId);
        UserRecord account = applicantAccount(uid);
        DocumentReference ref = db.collection("registrations").document(uid);
        DocumentReference userRef = db.collection("users").document(uid);
        DocumentReference indexRef = db.collection("usernames").document(username);
        return AdminFirestoreOperations.await(db.runTransaction(tx -> {
            DocumentSnapshot request = tx.get(ref).get();
            DocumentSnapshot user = tx.get(userRef).get();
            DocumentSnapshot index = tx.get(indexRef).get();
            DocumentSnapshot memberDoc = tx.get(db.collection("members").document(memberId)).get();
            if (!request.exists()) throw new ResourceNotFoundException();
            // Lost approval responses can be retried only for the exact approved mapping.
            if ("APPROVED".equals(request.getString("status")) && user.exists()
                    && username.equals(user.getString("username")) && memberId.equals(user.getString("memberId"))
                    && "MEMBER".equals(user.getString("role")) && Boolean.TRUE.equals(user.getBoolean("active")))
                return new UserProfile(uid, username, UserRole.MEMBER, memberId, true);
            String chosenUsername = request.getString("username");
            if (!"PENDING".equals(request.getString("status")) || user.exists()) throw new ConflictException();
            if (chosenUsername != null) {
                if (!username.equals(chosenUsername) || !passwordReady(account, username)
                        || !uid.equals(index.getString("uid")) || !"REGISTRATION".equals(index.getString("state"))) throw new ConflictException();
            } else if (index.exists()) throw new ConflictException(); // Legacy Google-only request.
            if (!memberDoc.exists() || !Boolean.TRUE.equals(memberDoc.getBoolean("active"))) throw new InvalidRequestException();
            // A second account must not gain access to an already claimed member's inventory.
            UsernameAndMemberUniqueness.requireUnclaimed(tx, db, username, memberId, null);
            Map<String,Object> values = Map.<String, Object>of("uid", uid, "username", username, "role", "MEMBER",
                    "memberId", memberId, "active", true, "createdAt", FieldValue.serverTimestamp());
            tx.create(userRef, values);
            Map<String, Object> indexValues = Map.of("uid", uid, "username", username, "role", "MEMBER", "memberId", memberId,
                    "state", "ACTIVE", "updatedAt", FieldValue.serverTimestamp());
            if (chosenUsername != null) tx.update(indexRef, indexValues);
            else tx.create(indexRef, indexValues);
            tx.update(ref, Map.of("status", "APPROVED", "reviewedBy", actor.uid(), "updatedAt", FieldValue.serverTimestamp()));
            return new UserProfile(uid, username, UserRole.MEMBER, memberId, true);
        }));
    }

    /**
     * เรียก googleEmail แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ข้อความ
     */
    private String googleEmail(String uid) {
        return googleEmail(googleAccount(uid));
    }

    /**
     * เรียก Arrays.stream แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param user ค่า user ชนิด UserRecord ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String googleEmail(UserRecord user) {
        return Arrays.stream(user.getProviderData()).filter(provider -> "google.com".equals(provider.getProviderId()))
                .map(provider -> provider.getEmail()).filter(Objects::nonNull).findFirst()
                .orElseThrow(() -> new AccessDeniedException("Google account required"));
    }

    /**
     * เรียก InternalEmail.of แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param user ค่า user ชนิด UserRecord ที่เมธอดรับมา
     * @param username ชื่อผู้ใช้สำหรับเข้าสู่ระบบ
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean passwordReady(UserRecord user, String username) {
        return InternalEmail.of(username).equals(user.getEmail())
                && Arrays.stream(user.getProviderData()).anyMatch(provider -> "password".equals(provider.getProviderId()));
    }

    /**
     * บัญชี Google ของผู้สมัครตอนแอดมินอนุมัติ: ถ้าบัญชีถูกปิด ถูกลบ หรือไม่มี Google แล้ว ต้องตอบ 409
     * ห้ามปล่อย AccessDeniedException (403) ออกไป เพราะหน้าแอดมินจะเข้าใจว่าแอดมินเองเสียสิทธิ์
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ค่าชนิด UserRecord
     */
    private UserRecord applicantAccount(String uid) {
        try {
            return googleAccount(uid);
        } catch (AccessDeniedException unavailable) {
            throw new ConflictException();
        }
    }

    /**
     * อ่านบัญชี Google ของผู้สมัครจาก Firebase Auth
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ค่าชนิด UserRecord
     */
    private UserRecord googleAccount(String uid) {
        AdminRequestValidator.uid(uid);
        try {
            UserRecord user = auth.getUser(uid);
            if (user.isDisabled()) throw new AccessDeniedException("Account disabled");
            googleEmail(user);
            return user;
        } catch (FirebaseAuthException error) {
            if (error.getAuthErrorCode() == AuthErrorCode.USER_NOT_FOUND)
                throw new AccessDeniedException("Account unavailable");
            throw new DataUnavailableException();
        }
    }

    /**
     * แปลงเอกสารคำขอสมัครใน Firestore เป็นข้อมูลที่ API ใช้
     *
     * @param doc ข้อมูลเอกสารที่อ่านจาก Firestore ที่ส่งเข้าเมธอด
     * @return ข้อมูลคำขอสมัครและสถานะ
     */
    private static Registration read(DocumentSnapshot doc) {
        return new Registration(doc.getId(), doc.getString("gameName"), doc.getString("email"), doc.getString("status"), doc.getString("username"));
    }
}
