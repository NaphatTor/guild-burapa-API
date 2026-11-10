package com.burapa.guildseedfinder.admin.account.service;

import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.common.AdminRequests;
import com.burapa.guildseedfinder.admin.common.AdminFirestore;
import com.burapa.guildseedfinder.admin.common.AdminAccess;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminAccountService {
    private final AdminAccountDao accounts;
    private final FirebaseAccountClient firebase;

    /** รับ DAO และ client ของ Firebase ที่ใช้จัดการบัญชี */
    public AdminAccountService(AdminAccountDao accounts, FirebaseAccountClient firebase) {
        this.accounts = accounts;
        this.firebase = firebase;
    }

    /** สร้างบัญชีใหม่ (เฉพาะ ADMIN): จองชื่อ สร้างผู้ใช้ใน Firebase เตรียมโปรไฟล์ แล้วเปิดใช้งาน */
    public UserProfile create(UserProfile actor, Map<String, Object> body) {
        AdminAccess.require(actor);
        com.burapa.guildseedfinder.admin.common.AdminRequests.AccountCreate request = AdminRequests.accountCreate(body);
        com.burapa.guildseedfinder.admin.account.Model.PendingAccount pending = accounts.reserve(request);
        firebase.ensureUser(pending, request.temporaryPassword());
        accounts.prepare(pending);
        firebase.enable(pending.uid());
        return accounts.activate(pending);
    }

    /** แก้ไขข้อมูลบัญชีตาม uid (เฉพาะ ADMIN) */
    public UserProfile patch(UserProfile actor, String uid, Map<String, Object> body) {
        AdminAccess.require(actor);
        return accounts.patch(AdminRequests.uid(uid), AdminRequests.accountPatch(body));
    }

    /** ตั้งรหัสผ่านใหม่ให้บัญชีที่ระบบนี้ดูแลอยู่ (เฉพาะ ADMIN) */
    public void resetPassword(UserProfile actor, String uid, Map<String, Object> body) {
        AdminAccess.require(actor);
        String validatedUid = AdminRequests.uid(uid);
        String password = AdminRequests.resetPassword(body);
        accounts.get(validatedUid); // Refuse password changes to Auth users unmanaged by this application.
        firebase.resetPassword(validatedUid, password);
    }
}
