package com.burapa.guildseedfinder.admin.account.controller;

import com.burapa.guildseedfinder.admin.account.service.AdminAccountService;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminAccountController {
    private final AdminAccountService accounts;

    /**
     * รับ service ของบัญชี
     *
     * @param accounts ตัวช่วย AdminAccountService ที่เมธอดนี้เรียกใช้
     */
    public AdminAccountController(AdminAccountService accounts) {
        this.accounts = accounts;
    }

    /**
     * POST สร้างบัญชีผู้ใช้ใหม่ ตอบ 201
     *
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ชื่อผู้ใช้ (username) รหัสผ่านชั่วคราว (temporaryPassword) บทบาท (role) และรหัสสมาชิก (memberId) ถ้ามี
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 201 พร้อมโปรไฟล์บัญชี
     */
    @PostMapping("/accounts")
    public ResponseEntity<UserProfile> createAccount(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(accounts.create(actor(authentication), body));
    }

    /**
     * PATCH แก้ไขบัญชีผู้ใช้ตาม uid
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebaseจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ช่องที่ต้องการแก้ ได้แก่ username, role, memberId และ active
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return โปรไฟล์บัญชี
     */
    @PatchMapping("/accounts/{uid}")
    public UserProfile patchAccount(@PathVariable String uid, @RequestBody Map<String, Object> body, Authentication authentication) {
        return accounts.patch(actor(authentication), uid, body);
    }

    /**
     * POST ตั้งรหัสผ่านใหม่ให้บัญชี ตอบ 204
     *
     * @param uid รหัสบัญชีผู้ใช้ใน Firebaseจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ รหัสผ่านชั่วคราวใหม่ (temporaryPassword)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 204 เมื่อสำเร็จ ไม่มีข้อมูลในเนื้อหาตอบกลับ
     */
    @PostMapping("/accounts/{uid}/reset-password")
    public ResponseEntity<Void> resetPassword(@PathVariable String uid, @RequestBody Map<String, Object> body,
                                            Authentication authentication) {
        accounts.resetPassword(actor(authentication), uid, body);
        return ResponseEntity.noContent().build();
    }

    /**
     * ดึง UserProfile ของผู้เรียกจาก Authentication
     *
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return โปรไฟล์บัญชี
     */
    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
