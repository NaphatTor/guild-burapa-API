package com.burapa.guildseedfinder.member.controller;

import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.member.Model.SaveMemberFlowerInventoryRequest;
import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryService;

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
    private final MemberFlowerInventoryService seeds;

    /**
     * สร้าง controller โดยรับ MemberService และ MemberFlowerInventoryService เข้ามาใช้
     *
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param seeds ตัวช่วย MemberFlowerInventoryService ที่เมธอดนี้เรียกใช้
     */
    public MemberController(MemberService members, MemberFlowerInventoryService seeds) { this.members = members; this.seeds = seeds; }

    /**
     * ดึงรายชื่อสมาชิกที่ active
     *
     * @return รายการข้อมูลสรุปของสมาชิก
     */
    @GetMapping
    public List<MemberSummary> list() { return members.listActive(); }

    /**
     * ดึงเมล็ดพันธุ์ที่สมาชิกคนนี้มี
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    @GetMapping("/{memberId}/seeds")
    public MemberFlowerInventory seeds(@PathVariable String memberId) { return seeds.load(memberId); }

    /**
     * บันทึกรายการเมล็ดพันธุ์ของสมาชิก โดยใช้ผู้ใช้ที่ล็อกอินอยู่ตรวจสิทธิ์
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @param request รายการรหัสดอกไม้ (flowerIds) และเลขเวอร์ชันก่อนบันทึก (expectedVersion)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    @PutMapping("/{memberId}/seeds")
    public MemberFlowerInventory saveSeeds(@PathVariable String memberId, @RequestBody SaveMemberFlowerInventoryRequest request,
                                   Authentication authentication) {
        return seeds.save(memberId, request, (UserProfile) authentication.getPrincipal());
    }
}
