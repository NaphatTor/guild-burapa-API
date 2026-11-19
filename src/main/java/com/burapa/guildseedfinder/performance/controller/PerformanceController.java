package com.burapa.guildseedfinder.performance.controller;

import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.RoundsInfo;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.service.PerformanceService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only results for any signed-in MEMBER or ADMIN. */
@RestController
@RequestMapping("/api/v1/performance")
public class PerformanceController {
    private final PerformanceService service;

    /** รับ PerformanceService มาใช้งาน (dependency injection) */
    public PerformanceController(PerformanceService service) { this.service = service; }

    /** ดูภาพรวมผลงานสมาชิกที่ยังอยู่ ตามจำนวนรอบล่าสุด recentRounds (ไม่ส่งใช้ค่าเริ่มต้น) */
    @GetMapping
    public PerformanceOverview overview(@RequestParam(name = "recentRounds", required = false) Integer recentRounds) {
        return service.overview(recentRounds);
    }

    /** ดูรายการรอบทั้งหมดพร้อมคะแนนเกณฑ์ผ่าน */
    @GetMapping("/rounds")
    public RoundsInfo rounds() { return service.roundsInfo(); }

    /** ตารางอันดับของรอบ (ไม่ส่ง roundNo = รอบล่าสุดที่มีผลบันทึก) คะแนนเท่ากันได้อันดับเดียวกัน */
    @GetMapping("/standings")
    public RoundStandings standings(@RequestParam(name = "roundNo", required = false) Integer roundNo) {
        return service.standings(roundNo);
    }

    /** ดูคะแนนทุกรอบของสมาชิกหนึ่งคน */
    @GetMapping("/members/{memberId}/scores")
    public List<RoundScore> memberScores(@PathVariable String memberId) { return service.memberScores(memberId); }

    /** ดูประวัติยอดบริจาคสะสมของสมาชิกหนึ่งคน */
    @GetMapping("/members/{memberId}/donations")
    public DonationHistory donations(@PathVariable String memberId) { return service.donationHistory(memberId); }
}
