package com.burapa.guildseedfinder.admin.account.Model;

import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.firebase.InternalEmail;

public record PendingAccount(String uid, String username, UserRole role, String memberId) {
    /**
     * สร้างอีเมลภายในจาก username สำหรับใช้กับ Firebase Auth
     *
     * @return ข้อความ
     */
    public String internalEmail() { return InternalEmail.of(username); }
}
