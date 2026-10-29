package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserRole;

record PendingAccount(String uid, String username, UserRole role, String memberId) {
    /** สร้างอีเมลภายในจาก username สำหรับใช้กับ Firebase Auth */
    String internalEmail() { return username + "@burapa-ed6dd.firebaseapp.com"; }
}
