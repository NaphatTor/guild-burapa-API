package com.burapa.guildseedfinder.admin.account.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Repository;

import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.common.AdminFirestoreOperations;
import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.auth.service.UsernameAndMemberUniqueness;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.common.firebase.FirestoreDocumentIdValidator;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.Transaction;

@Repository
public class AdminAccountDao {
    private final Firestore firestore;

    /**
     * รับ Firestore มาใช้อ่านและเขียนข้อมูลบัญชี
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public AdminAccountDao(Firestore firestore) { this.firestore = firestore; }

    /**
     * จองชื่อผู้ใช้ใน usernames (PROVISIONING) ด้วย transaction ถ้าชื่อซ้ำโยน Conflict
     *
     * @param request ค่า request ชนิด AdminRequestValidator.AccountCreate ที่เมธอดรับมา
     * @return ข้อมูลบัญชีที่กำลังสร้าง
     */
    public PendingAccount reserve(AdminRequestValidator.AccountCreate request) {
        DocumentReference index = firestore.collection("usernames").document(request.username());
        String proposedUid = UUID.randomUUID().toString();
        return AdminFirestoreOperations.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot reservation = transaction.get(index).get();
            requireMember(transaction, request.memberId());
            if (reservation.exists()) {
                String uid = reservation.getString("uid");
                if (!"PROVISIONING".equals(reservation.getString("state")) || uid == null
                        || !request.username().equals(reservation.getString("username"))
                        || !request.role().name().equals(reservation.getString("role"))
                        || !Objects.equals(request.memberId(), reservation.getString("memberId")))
                    throw new ConflictException();
                return new PendingAccount(uid, request.username(), request.role(), request.memberId());
            }
            // Covers manually provisioned profiles that predate the username index, and a member another account already holds.
            UsernameAndMemberUniqueness.requireUnclaimed(transaction, firestore, request.username(), request.memberId(), null);
            PendingAccount pending = new PendingAccount(proposedUid, request.username(), request.role(), request.memberId());
            Map<String, Object> values = metadata(pending);
            values.put("state", "PROVISIONING");
            values.put("createdAt", FieldValue.serverTimestamp());
            values.put("updatedAt", FieldValue.serverTimestamp());
            transaction.create(index, values);
            return pending;
        }));
    }

    /**
     * สร้างโปรไฟล์ users แบบยังไม่ active หรือตรวจว่าโปรไฟล์เดิมตรงกับที่จองไว้
     *
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     */
    public void prepare(PendingAccount pending) {
        DocumentReference user = firestore.collection("users").document(pending.uid());
        AdminFirestoreOperations.await(firestore.runTransaction(transaction -> {
            String state = requireReservation(transaction, pending);
            DocumentSnapshot existing = transaction.get(user).get();
            requireMember(transaction, pending.memberId());
            if (existing.exists()) {
                requireMatchingProfile(existing, pending);
                if (!"ACTIVE".equals(state) && !Boolean.TRUE.equals(existing.get("provisioning")))
                    throw new ConflictException();
            } else {
                if (!"PROVISIONING".equals(state)) throw new DataUnavailableException();
                Map<String, Object> values = metadata(pending);
                values.put("internalEmail", pending.internalEmail());
                values.put("active", false);
                values.put("provisioning", true);
                values.put("createdAt", FieldValue.serverTimestamp());
                values.put("updatedAt", FieldValue.serverTimestamp());
                transaction.create(user, values);
            }
            return null;
        }));
    }

    /**
     * เปิดใช้งานบัญชี (active=true) และเปลี่ยนสถานะการจองเป็น ACTIVE ใน transaction
     *
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     * @return โปรไฟล์บัญชี
     */
    public UserProfile activate(PendingAccount pending) {
        DocumentReference user = firestore.collection("users").document(pending.uid());
        DocumentReference index = firestore.collection("usernames").document(pending.username());
        return AdminFirestoreOperations.await(firestore.runTransaction(transaction -> {
            String state = requireReservation(transaction, pending);
            DocumentSnapshot existing = transaction.get(user).get();
            requireMember(transaction, pending.memberId());
            if (!existing.exists()) throw new DataUnavailableException();
            requireMatchingProfile(existing, pending);
            if ("ACTIVE".equals(state)) return profile(existing);
            if (!Boolean.TRUE.equals(existing.get("provisioning"))) throw new ConflictException();
            transaction.update(user, Map.of("active", true, "provisioning", false, "updatedAt", FieldValue.serverTimestamp()));
            transaction.update(index, Map.of("state", "ACTIVE", "updatedAt", FieldValue.serverTimestamp()));
            return new UserProfile(pending.uid(), pending.username(), pending.role(), pending.memberId(), true);
        }));
    }

    /**
     * อ่านโปรไฟล์ผู้ใช้ตาม uid ถ้าไม่พบหรือกำลัง provisioning จะโยน exception
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return โปรไฟล์บัญชี
     */
    public UserProfile get(String uid) {
        DocumentSnapshot document = AdminFirestoreOperations.await(firestore.collection("users").document(uid).get());
        return managedProfile(document);
    }

    /**
     * แก้ role, memberId, active ของบัญชีใน transaction และกัน ADMIN active คนสุดท้ายถูกลดสิทธิ์
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param patch ค่า patch ชนิด AdminRequestValidator.AccountPatch ที่เมธอดรับมา
     * @return โปรไฟล์บัญชี
     */
    public UserProfile patch(String uid, AdminRequestValidator.AccountPatch patch) {
        DocumentReference reference = firestore.collection("users").document(uid);
        return AdminFirestoreOperations.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot document = transaction.get(reference).get();
            UserProfile current = managedProfile(document);
            UserProfile desired = AdminRequestValidator.merge(current, patch);
            requireMember(transaction, desired.memberId());
            // A member may be held by one account only, however the mapping is written.
            if (!Objects.equals(current.memberId(), desired.memberId()))
                UsernameAndMemberUniqueness.requireMemberUnclaimed(transaction, firestore, desired.memberId(), uid);
            // The last active ADMIN cannot be demoted or deactivated (self included): no API path could restore access.
            if (isActiveAdmin(current) && !isActiveAdmin(desired)) requireAnotherActiveAdmin(transaction, uid);
            Map<String, Object> values = new HashMap<>();
            values.put("role", desired.role().name());
            values.put("memberId", desired.memberId());
            values.put("active", desired.active());
            values.put("updatedAt", FieldValue.serverTimestamp());
            transaction.update(reference, values);
            return desired;
        }));
    }

    /**
     * เช็กว่าโปรไฟล์เป็น ADMIN ที่ยัง active
     *
     * @param profile โปรไฟล์บัญชี ที่ส่งเข้าเมธอด
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean isActiveAdmin(UserProfile profile) { return profile.active() && profile.role() == UserRole.ADMIN; }

    /**
     * Reads the active-ADMIN set inside the same transaction as the write. Firestore serializes two transactions that read and
     * change this set, so two ADMINs demoting each other at once cannot both succeed: the later retry sees only one left.
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param changingUid ค่า changingUid ชนิด String ที่เมธอดรับมา
     */
    private void requireAnotherActiveAdmin(Transaction transaction, String changingUid) throws Exception {
        QuerySnapshot admins = transaction.get(firestore.collection("users")
                .whereEqualTo("role", UserRole.ADMIN.name()).whereEqualTo("active", true)).get();
        if (admins.getDocuments().stream().noneMatch(admin -> !admin.getId().equals(changingUid))) throw new ConflictException();
    }

    /**
     * ตรวจว่าการจองชื่อผู้ใช้ตรงกับบัญชีที่รอสร้าง แล้วคืน state (PROVISIONING หรือ ACTIVE)
     *
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     * @return ข้อความ
     */
    private String requireReservation(Transaction transaction, PendingAccount pending) throws Exception {
        DocumentSnapshot document = transaction.get(firestore.collection("usernames").document(pending.username())).get();
        if (!document.exists() || !pending.uid().equals(document.get("uid"))
                || !pending.username().equals(document.get("username"))
                || !pending.role().name().equals(document.get("role"))
                || !Objects.equals(pending.memberId(), document.get("memberId"))) throw new ConflictException();
        Object state = document.get("state");
        if (!(state instanceof String text) || !(text.equals("PROVISIONING") || text.equals("ACTIVE")))
            throw new DataUnavailableException();
        return text;
    }

    /**
     * ตรวจว่า member ที่อ้างถึงมีอยู่จริง (ข้ามถ้า memberId เป็น null)
     *
     * @param transaction ชุดงาน Firestore ที่อ่านหรือบันทึกข้อมูลร่วมกัน
     * @param memberId รหัสสมาชิก
     */
    private void requireMember(Transaction transaction, String memberId) throws Exception {
        if (memberId == null) return;
        DocumentSnapshot document = transaction.get(firestore.collection("members").document(memberId)).get();
        if (!document.exists()) throw new InvalidRequestException();
    }

    /**
     * สร้าง Map ข้อมูลพื้นฐาน (uid, username, role, memberId) สำหรับบันทึกลง Firestore
     *
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    private static Map<String, Object> metadata(PendingAccount pending) {
        Map<String, Object> result = new HashMap<>();
        result.put("uid", pending.uid());
        result.put("username", pending.username());
        result.put("role", pending.role().name());
        result.put("memberId", pending.memberId());
        return result;
    }

    /**
     * แปลงเอกสารเป็น UserProfile โดยโยน exception ถ้าไม่พบหรือยัง provisioning อยู่
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return โปรไฟล์บัญชี
     */
    private static UserProfile managedProfile(DocumentSnapshot document) {
        if (!document.exists()) throw new ResourceNotFoundException();
        if (Boolean.TRUE.equals(document.get("provisioning"))) throw new ConflictException();
        return profile(document);
    }

    /**
     * ตรวจว่าโปรไฟล์ที่เก็บไว้ตรงกับบัญชีที่รอสร้าง ถ้าไม่ตรงโยน Conflict
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @param pending ข้อมูลบัญชีที่กำลังสร้าง ที่ส่งเข้าเมธอด
     */
    private static void requireMatchingProfile(DocumentSnapshot document, PendingAccount pending) {
        UserProfile stored = profile(document);
        if (!stored.uid().equals(pending.uid()) || !stored.username().equals(pending.username())
                || stored.role() != pending.role() || !Objects.equals(stored.memberId(), pending.memberId()))
            throw new ConflictException();
    }

    /**
     * แปลงเอกสาร Firestore เป็น UserProfile พร้อมตรวจข้อมูล ถ้าผิดปกติโยน DataUnavailable
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return โปรไฟล์บัญชี
     */
    private static UserProfile profile(DocumentSnapshot document) {
        Map<String, Object> data = document.getData();
        if (data == null || !document.getId().equals(data.get("uid"))
                || !(data.get("username") instanceof String username) || !FirestoreDocumentIdValidator.isStoredUsername(username)
                || !(data.get("role") instanceof String roleName)
                || !(data.get("active") instanceof Boolean active)) throw new DataUnavailableException();
        UserRole role;
        try { role = UserRole.valueOf(roleName); }
        catch (IllegalArgumentException exception) { throw new DataUnavailableException(); }
        Object member = data.get("memberId");
        if ((member != null && !(member instanceof String))
                || (role == UserRole.MEMBER && (!(member instanceof String text) || text.isBlank())))
            throw new DataUnavailableException();
        return new UserProfile(document.getId(), username, role, (String) member, active);
    }
}
