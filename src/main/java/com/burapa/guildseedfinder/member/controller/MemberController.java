package com.burapa.guildseedfinder.member.controller;

import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.member.Model.SaveSeedsRequest;
import com.burapa.guildseedfinder.member.Model.SeedInventory;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.service.SeedService;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/v1/members")
public class MemberController {
    private final MemberService members;
    private final SeedService seeds;

    /** สร้าง controller โดยรับ MemberService และ SeedService เข้ามาใช้ */
    public MemberController(MemberService members, SeedService seeds) { this.members = members; this.seeds = seeds; }

    /** ดึงรายชื่อสมาชิกที่ active */
    @GetMapping
    public List<MemberSummary> list() { return members.listActive(); }

    /** ดึงเมล็ดพันธุ์ที่สมาชิกคนนี้มี */
    @GetMapping("/{memberId}/seeds")
    public SeedInventory seeds(@PathVariable String memberId) { return seeds.load(memberId); }

    /** บันทึกรายการเมล็ดพันธุ์ของสมาชิก โดยใช้ผู้ใช้ที่ล็อกอินอยู่ตรวจสิทธิ์ */
    @PutMapping("/{memberId}/seeds")
    public SeedInventory saveSeeds(@PathVariable String memberId, @RequestBody SaveSeedsRequest request,
                                   Authentication authentication) {
        return seeds.save(memberId, request, (UserProfile) authentication.getPrincipal());
    }
}
