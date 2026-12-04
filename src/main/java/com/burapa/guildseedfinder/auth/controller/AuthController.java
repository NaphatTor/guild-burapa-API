package com.burapa.guildseedfinder.auth.controller;

import com.burapa.guildseedfinder.auth.Model.UserProfile;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    /**
     * GET คืนโปรไฟล์ของผู้ใช้ที่ล็อกอินอยู่
     *
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 200 พร้อมโปรไฟล์จาก Authentication
     */
    @GetMapping("/me")
    public ResponseEntity<UserProfile> me(Authentication authentication) {
        return ResponseEntity.ok((UserProfile) authentication.getPrincipal());
    }
}
