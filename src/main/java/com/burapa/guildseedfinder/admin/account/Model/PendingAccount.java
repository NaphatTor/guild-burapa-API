package com.burapa.guildseedfinder.admin.account.Model;

import com.burapa.guildseedfinder.auth.Model.UserRole;

public record PendingAccount(String uid, String username, UserRole role, String memberId) {
    /** สร้างอีเมลภายในจาก username สำหรับใช้กับ Firebase Auth */
    public String internalEmail() { return username + "@burapa-ed6dd.firebaseapp.com"; }
}
