package com.burapa.guildseedfinder.admin.member.controller;

import com.burapa.guildseedfinder.admin.member.service.AdminMemberService;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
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
public class AdminMemberController {
    private final AdminMemberService members;

    /**
     * รับ service ของสมาชิก
     *
     * @param members ตัวช่วย AdminMemberService ที่เมธอดนี้เรียกใช้
     */
    public AdminMemberController(AdminMemberService members) {
        this.members = members;
    }

    /**
     * POST สร้างสมาชิกใหม่ ตอบ 201
     *
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ชื่อในเกม (gameName) ชื่อเล่น (nickname) และสถานะใช้งาน (active)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 201 พร้อมข้อมูลสรุปของสมาชิก
     */
    @PostMapping("/members")
    public ResponseEntity<MemberSummary> createMember(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(members.create(actor(authentication), body));
    }

    /**
     * PATCH แก้ไขข้อมูลสมาชิกตาม memberId
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ช่องที่ต้องการแก้ ได้แก่ gameName, nickname และ active
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return ข้อมูลสรุปของสมาชิก
     */
    @PatchMapping("/members/{memberId}")
    public MemberSummary patchMember(@PathVariable String memberId, @RequestBody Map<String, Object> body,
                                     Authentication authentication) {
        return members.patch(actor(authentication), memberId, body);
    }

    /**
     * ดึง UserProfile ของผู้เรียกจาก Authentication
     *
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return โปรไฟล์บัญชี
     */
    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
