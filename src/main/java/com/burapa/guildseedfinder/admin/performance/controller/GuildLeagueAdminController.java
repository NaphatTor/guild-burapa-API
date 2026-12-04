package com.burapa.guildseedfinder.admin.performance.controller;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.performance.service.GuildLeaguePerformanceService;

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
public class GuildLeagueAdminController {
    private final GuildLeaguePerformanceService service;

    /**
     * รับ GuildLeaguePerformanceService มาใช้งาน (dependency injection)
     *
     * @param service ตัวช่วย GuildLeaguePerformanceService ที่เมธอดนี้เรียกใช้
     */
    public GuildLeagueAdminController(GuildLeaguePerformanceService service) { this.service = service; }

    /**
     * สร้างรอบการแข่งขันใหม่ (ADMIN) ตอบ 201 พร้อมรอบที่สร้าง
     *
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ เลขรอบ (roundNo) และวันที่แข่ง (date)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 201 พร้อมข้อมูลรอบการแข่งขัน
     */
    @PostMapping("/rounds")
    public ResponseEntity<CompetitionRound> createRound(@RequestBody Map<String, Object> body, Authentication authentication) {
        return ResponseEntity.status(201).body(service.createRound(actor(authentication), body));
    }

    /**
     * แก้วันที่ของรอบที่ระบุด้วย roundNo (ADMIN)
     *
     * @param roundNo เลขรอบการแข่งขันจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ วันที่แข่งใหม่ (date)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return ข้อมูลรอบการแข่งขัน
     */
    @PatchMapping("/rounds/{roundNo}")
    public CompetitionRound updateRound(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                        Authentication authentication) {
        return service.updateRound(actor(authentication), roundNo, body);
    }

    /**
     * บันทึกคะแนนของสมาชิกหลายคนในรอบนั้นพร้อมกัน (ADMIN) ตอบ 204
     *
     * @param roundNo เลขรอบการแข่งขันจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ รายการคะแนนที่จะบันทึก (entries)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 204 เมื่อสำเร็จ ไม่มีข้อมูลในเนื้อหาตอบกลับ
     */
    @PutMapping("/rounds/{roundNo}/scores")
    public ResponseEntity<Void> saveScores(@PathVariable String roundNo, @RequestBody Map<String, Object> body,
                                           Authentication authentication) {
        service.saveScores(actor(authentication), roundNo, body);
        return ResponseEntity.noContent().build();
    }

    /**
     * ประวัติการแก้คะแนนของรอบ ใหม่สุดก่อน (ADMIN)
     *
     * @param roundNo เลขรอบการแข่งขันจากเส้นทาง URL
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return รายการรายการแก้คะแนน
     */
    @GetMapping("/rounds/{roundNo}/history")
    public List<ScoreHistoryEntry> history(@PathVariable String roundNo, Authentication authentication) {
        return service.scoreHistory(actor(authentication), roundNo);
    }

    /**
     * เพิ่มยอดบริจาคสะสมของสมาชิก (ADMIN) ตอบ 201 พร้อมรายการที่บันทึก
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ ยอดบริจาคสะสม (total) และวันที่บันทึก (recordedOn)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return HTTP 201 พร้อมข้อมูลยอดบริจาคที่บันทึก
     */
    @PostMapping("/members/{memberId}/donations")
    public ResponseEntity<DonationRecord> addDonation(@PathVariable String memberId, @RequestBody Map<String, Object> body,
                                                      Authentication authentication) {
        return ResponseEntity.status(201).body(service.addDonation(actor(authentication), memberId, body));
    }

    /**
     * บันทึกคะแนนเกณฑ์ผ่าน (passThreshold) แล้วคืนค่าที่บันทึก (ADMIN)
     *
     * @param body ข้อมูล JSON จากคำขอ ได้แก่ คะแนนขั้นต่ำที่จะผ่าน (passThreshold)
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return ค่า passThreshold ที่บันทึกแล้ว
     */
    @PutMapping("/settings")
    public Map<String, Integer> saveSettings(@RequestBody Map<String, Object> body, Authentication authentication) {
        return Map.of("passThreshold", service.saveThreshold(actor(authentication), body));
    }

    /**
     * ดึงโปรไฟล์ผู้ใช้ที่ล็อกอินอยู่จาก Authentication
     *
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้ ใช้อ่านบัญชีที่ส่งคำขอ
     * @return โปรไฟล์บัญชี
     */
    private static UserProfile actor(Authentication authentication) { return (UserProfile) authentication.getPrincipal(); }
}
