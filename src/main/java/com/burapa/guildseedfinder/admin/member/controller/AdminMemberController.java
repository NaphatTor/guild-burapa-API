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

    /** รับ service ของสมาชิก */
    public AdminMemberController(AdminMemberService members) {
        this.members = members;
    }

    /** POST สร้างสมาชิกใหม่ ตอบ 201 */
    @PostMapping("/members")
    public ResponseEntity<MemberSummary> createMember(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(members.create(actor(authentication), body));
    }

    /** PATCH แก้ไขข้อมูลสมาชิกตาม memberId */
    @PatchMapping("/members/{memberId}")
    public MemberSummary patchMember(@PathVariable String memberId, @RequestBody Map<String, Object> body,
                                     Authentication authentication) {
        return members.patch(actor(authentication), memberId, body);
    }

    /** ดึง UserProfile ของผู้เรียกจาก Authentication */
    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
