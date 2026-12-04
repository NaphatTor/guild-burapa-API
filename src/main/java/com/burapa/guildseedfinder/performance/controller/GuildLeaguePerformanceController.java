package com.burapa.guildseedfinder.performance.controller;

import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.LeagueRoundsAndPassThreshold;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.service.GuildLeaguePerformanceService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only results for any signed-in MEMBER or ADMIN. */
@RestController
@RequestMapping("/api/v1/performance")
public class GuildLeaguePerformanceController {
    private final GuildLeaguePerformanceService service;

    /**
     * รับ GuildLeaguePerformanceService มาใช้งาน (dependency injection)
     *
     * @param service ตัวช่วย GuildLeaguePerformanceService ที่เมธอดนี้เรียกใช้
     */
    public GuildLeaguePerformanceController(GuildLeaguePerformanceService service) { this.service = service; }

    /**
     * ดูภาพรวมผลงานสมาชิกที่ยังอยู่ ตามจำนวนรอบล่าสุด recentRounds (ไม่ส่งใช้ค่าเริ่มต้น)
     *
     * @param recentRounds จำนวนรอบล่าสุดที่ต้องการ จาก query ของ URL ส่งหรือเว้นไว้ก็ได้
     * @return ข้อมูลภาพรวมผลงานของกิลด์
     */
    @GetMapping
    public PerformanceOverview overview(@RequestParam(name = "recentRounds", required = false) Integer recentRounds) {
        return service.overview(recentRounds);
    }

    /**
     * ดูรายการรอบทั้งหมดพร้อมคะแนนเกณฑ์ผ่าน
     *
     * @return ข้อมูลรอบการแข่งขัน
     */
    @GetMapping("/rounds")
    public LeagueRoundsAndPassThreshold rounds() { return service.roundsInfo(); }

    /**
     * ตารางอันดับของรอบ (ไม่ส่ง roundNo = รอบล่าสุดที่มีผลบันทึก) คะแนนเท่ากันได้อันดับเดียวกัน
     *
     * @param roundNo เลขรอบจาก query ของ URL ถ้าไม่ส่งจะใช้รอบล่าสุดที่มีผลบันทึก
     * @return ตารางอันดับของรอบ
     */
    @GetMapping("/standings")
    public RoundStandings standings(@RequestParam(name = "roundNo", required = false) Integer roundNo) {
        return service.standings(roundNo);
    }

    /**
     * ดูคะแนนทุกรอบของสมาชิกหนึ่งคน
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @return รายการคะแนนของรอบ
     */
    @GetMapping("/members/{memberId}/scores")
    public List<RoundScore> memberScores(@PathVariable String memberId) { return service.memberScores(memberId); }

    /**
     * ดูประวัติยอดบริจาคสะสมของสมาชิกหนึ่งคน
     *
     * @param memberId รหัสสมาชิกจากเส้นทาง URL
     * @return ประวัติยอดบริจาค
     */
    @GetMapping("/members/{memberId}/donations")
    public DonationHistory donations(@PathVariable String memberId) { return service.donationHistory(memberId); }
}
