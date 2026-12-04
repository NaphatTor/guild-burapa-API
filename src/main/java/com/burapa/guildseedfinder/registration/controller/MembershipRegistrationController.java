package com.burapa.guildseedfinder.registration.controller;

import com.burapa.guildseedfinder.registration.service.MembershipRegistrationService;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth/registration")
public class MembershipRegistrationController {
    private final MembershipRegistrationService registrations;
    /**
     * สร้าง MembershipRegistrationController และเตรียมค่าที่คลาสนี้ใช้
     *
     * @param registrations ตัวช่วย MembershipRegistrationService ที่เมธอดนี้เรียกใช้
     */
    public MembershipRegistrationController(MembershipRegistrationService registrations) { this.registrations = registrations; }

    /**
     * อ่านสถานะการสมัครของบัญชีที่เข้าสู่ระบบอยู่
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return ข้อมูลคำขอสมัครและสถานะ
     */
    @GetMapping
    public MembershipRegistrationService.Registration status(Authentication auth) { return registrations.status((String) auth.getPrincipal()); }

    /**
     * รับข้อมูลสมัครของบัญชีที่เข้าสู่ระบบอยู่และส่งไปประมวลผล
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ชื่อในเกม (gameName) และชื่อผู้ใช้ (username)
     * @return คำขอสมัครพร้อมสถานะล่าสุด เช่น SETUP หรือ PENDING
     */
    @PostMapping
    public MembershipRegistrationService.Registration submit(Authentication auth, @RequestBody Map<String, Object> body) {
        return registrations.submit((String) auth.getPrincipal(), body);
    }
}
