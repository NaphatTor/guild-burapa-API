package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.member.MemberSummary;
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
public class AdminController {
    private final AdminAccountService accounts;
    private final AdminMemberService members;

    /** รับ service ของบัญชีและสมาชิก */
    public AdminController(AdminAccountService accounts, AdminMemberService members) {
        this.accounts = accounts;
        this.members = members;
    }

    /** POST สร้างบัญชีผู้ใช้ใหม่ ตอบ 201 */
    @PostMapping("/accounts")
    public ResponseEntity<UserProfile> createAccount(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(accounts.create(actor(authentication), body));
    }

    /** PATCH แก้ไขบัญชีผู้ใช้ตาม uid */
    @PatchMapping("/accounts/{uid}")
    public UserProfile patchAccount(@PathVariable String uid, @RequestBody Map<String, Object> body, Authentication authentication) {
        return accounts.patch(actor(authentication), uid, body);
    }

    /** POST ตั้งรหัสผ่านใหม่ให้บัญชี ตอบ 204 */
    @PostMapping("/accounts/{uid}/reset-password")
    public ResponseEntity<Void> resetPassword(@PathVariable String uid, @RequestBody Map<String, Object> body,
                                            Authentication authentication) {
        accounts.resetPassword(actor(authentication), uid, body);
        return ResponseEntity.noContent().build();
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
