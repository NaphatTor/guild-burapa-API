package com.burapa.guildseedfinder.admin.registration.controller;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.registration.service.MembershipRegistrationService;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/registrations")
public class AdminMembershipRegistrationController {
    private final MembershipRegistrationService registrations;
    /**
     * สร้าง AdminMembershipRegistrationController และเตรียมค่าที่คลาสนี้ใช้
     *
     * @param registrations ตัวช่วย MembershipRegistrationService ที่เมธอดนี้เรียกใช้
     */
    public AdminMembershipRegistrationController(MembershipRegistrationService registrations) { this.registrations = registrations; }

    /**
     * อ่านรายการคำขอสมัครที่รอให้แอดมินตรวจ
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return รายการข้อมูลคำขอสมัครและสถานะ
     */
    @GetMapping
    public List<MembershipRegistrationService.Registration> pending(Authentication auth) {
        return registrations.pending((UserProfile) auth.getPrincipal());
    }

    /**
     * อนุมัติคำขอสมัครและเชื่อมบัญชีกับสมาชิก
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @param uid รหัสบัญชีผู้ใช้ใน Firebaseจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ชื่อผู้ใช้ (username) และรหัสสมาชิก (memberId) ที่จะผูกกับบัญชี
     * @return โปรไฟล์บัญชี
     */
    @PostMapping("/{uid}/approve")
    public UserProfile approve(Authentication auth, @PathVariable String uid, @RequestBody Map<String, Object> body) {
        return registrations.approve((UserProfile) auth.getPrincipal(), uid, body);
    }

    /**
     * ปฏิเสธคำขอสมัครของบัญชีที่ระบุ
     *
     * @param auth ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @param uid รหัสบัญชีผู้ใช้ใน Firebaseจากเส้นทาง URL
     */
    @PostMapping("/{uid}/reject")
    public void reject(Authentication auth, @PathVariable String uid) {
        registrations.reject((UserProfile) auth.getPrincipal(), uid);
    }
}
