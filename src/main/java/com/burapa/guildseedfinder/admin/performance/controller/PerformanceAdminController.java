package com.burapa.guildseedfinder.admin.performance.controller;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.performance.service.PerformanceService;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** ADMIN tools: rounds, scores, cumulative donations and the pass threshold. */
@RestController
@RequestMapping("/api/v1/admin/performance")
public class PerformanceAdminController {
    private final PerformanceService service;

    /** รับ PerformanceService มาใช้งาน (dependency injection) */
    public PerformanceAdminController(PerformanceService service) { this.service = service; }

    /** สร้างรอบการแข่งขันใหม่ (ADMIN) ตอบ 201 พร้อมรอบที่สร้าง */
    @PostMapping("/rounds")
    public ResponseEntity<CompetitionRound> createRound(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(service.createRound(actor(authentication), body));
    }

    /** แก้วันที่ของรอบที่ระบุด้วย roundNo (ADMIN) */
    @PatchMapping("/rounds/{roundNo}")
    public CompetitionRound updateRound(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                        Authentication authentication) {
        return service.updateRound(actor(authentication), roundNo, body);
    }

    /** บันทึกคะแนนของสมาชิกหลายคนในรอบนั้นพร้อมกัน (ADMIN) ตอบ 204 */
    @PutMapping("/rounds/{roundNo}/scores")
    public ResponseEntity<Void> saveScores(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                           Authentication authentication) {
        service.saveScores(actor(authentication), roundNo, body);
        return ResponseEntity.noContent().build();
    }

    /** ประวัติการแก้คะแนนของรอบ ใหม่สุดก่อน (ADMIN) */
    @GetMapping("/rounds/{roundNo}/history")
    public List<ScoreHistoryEntry> history(@PathVariable String roundNo, Authentication authentication) {
        return service.scoreHistory(actor(authentication), roundNo);
    }

    /** เพิ่มยอดบริจาคสะสมของสมาชิก (ADMIN) ตอบ 201 พร้อมรายการที่บันทึก */
    @PostMapping("/members/{memberId}/donations")
    public ResponseEntity<DonationRecord> addDonation(@PathVariable String memberId, @RequestBody Map<String, Object> body,
                                                      Authentication authentication) {
        return ResponseEntity.status(201).body(service.addDonation(actor(authentication), memberId, body));
    }

    /** บันทึกคะแนนเกณฑ์ผ่าน (passThreshold) แล้วคืนค่าที่บันทึก (ADMIN) */
    @PutMapping("/settings")
    public Map<String, Integer> saveSettings(@RequestBody Map<String, Object> body, Authentication authentication) {
        return Map.of("passThreshold", service.saveThreshold(actor(authentication), body));
    }

    /** ดึงโปรไฟล์ผู้ใช้ที่ล็อกอินอยู่จาก Authentication */
    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
