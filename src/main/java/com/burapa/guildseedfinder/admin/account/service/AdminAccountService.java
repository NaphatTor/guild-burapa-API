package com.burapa.guildseedfinder.admin.account.service;

import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;
import com.burapa.guildseedfinder.admin.common.AdminFirestoreOperations;
import com.burapa.guildseedfinder.admin.common.AdminPermissionCheck;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminAccountService {
    private final AdminAccountDao accounts;
    private final FirebaseAccountClient firebase;

    /**
     * รับ DAO และ client ของ Firebase ที่ใช้จัดการบัญชี
     *
     * @param accounts ตัวช่วย AdminAccountDao ที่เมธอดนี้เรียกใช้
     * @param firebase ตัวช่วย FirebaseAccountClient ที่เมธอดนี้เรียกใช้
     */
    public AdminAccountService(AdminAccountDao accounts, FirebaseAccountClient firebase) {
        this.accounts = accounts;
        this.firebase = firebase;
    }

    /**
     * สร้างบัญชีใหม่ (เฉพาะ ADMIN): จองชื่อ สร้างผู้ใช้ใน Firebase เตรียมโปรไฟล์ แล้วเปิดใช้งาน
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return โปรไฟล์บัญชี
     */
    public UserProfile create(UserProfile actor, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        AdminRequestValidator.AccountCreate request = AdminRequestValidator.accountCreate(body);
        PendingAccount pending = accounts.reserve(request);
        firebase.ensureUser(pending, request.temporaryPassword());
        accounts.prepare(pending);
        firebase.enable(pending.uid());
        return accounts.activate(pending);
    }

    /**
     * แก้ไขข้อมูลบัญชีตาม uid (เฉพาะ ADMIN)
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return โปรไฟล์บัญชี
     */
    public UserProfile patch(UserProfile actor, String uid, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        return accounts.patch(AdminRequestValidator.uid(uid), AdminRequestValidator.accountPatch(body));
    }

    /**
     * ตั้งรหัสผ่านใหม่ให้บัญชีที่ระบบนี้ดูแลอยู่ (เฉพาะ ADMIN)
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @param body ข้อมูลที่รับมา ได้แก่ รหัสผ่านชั่วคราวใหม่ (temporaryPassword)
     */
    public void resetPassword(UserProfile actor, String uid, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        String validatedUid = AdminRequestValidator.uid(uid);
        String password = AdminRequestValidator.resetPassword(body);
        accounts.get(validatedUid); // Refuse password changes to Auth users unmanaged by this application.
        firebase.resetPassword(validatedUid, password);
    }
}
