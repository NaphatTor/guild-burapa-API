package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.MemberPerformance;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.LeagueRoundsAndPassThreshold;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;

import com.burapa.guildseedfinder.admin.common.AdminPermissionCheck;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GuildLeaguePerformanceService {
    private final GuildLeaguePerformanceFirestoreDao performance;
    private final MemberService members;
    private final ApiReadCaches caches;

    /**
     * สร้างโดยปิด cache ใช้กับโค้ดที่สร้าง service เองโดยไม่ผ่าน Spring (เช่นเทสต์)
     *
     * @param performance ตัวช่วย GuildLeaguePerformanceFirestoreDao ที่เมธอดนี้เรียกใช้
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     */
    public GuildLeaguePerformanceService(GuildLeaguePerformanceFirestoreDao performance, MemberService members) {
        this(performance, members, ApiReadCaches.disabled());
    }

    /**
     * รับ DAO ผลงาน MemberService และ cache ของการอ่าน (dependency injection)
     *
     * @param performance ตัวช่วย GuildLeaguePerformanceFirestoreDao ที่เมธอดนี้เรียกใช้
     * @param members ตัวช่วย MemberService ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ApiReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public GuildLeaguePerformanceService(GuildLeaguePerformanceFirestoreDao performance, MemberService members, ApiReadCaches caches) {
        this.performance = performance;
        this.members = members;
        this.caches = caches;
    }

    /**
     * Active members only: anyone who left is left out of the list, while their stored history stays untouched.
     * Scores are returned for the newest {@code recentRounds} rounds.
     * @param recentRounds จำนวนรอบล่าสุดที่ต้องการ
     * @return ข้อมูลภาพรวมผลงานของกิลด์
     */
    public PerformanceOverview overview(Integer recentRounds) {
        int window = LeaguePerformanceRequestValidator.recentRounds(recentRounds);
        // แยก cache ตามจำนวนรอบที่ขอ เพราะแต่ละค่าได้ชุดคะแนนต่างกัน
        return caches.get(ApiReadCaches.Key.PERFORMANCE, "overview:" + window, () -> loadOverview(window));
    }

    /**
     * อ่าน overview จาก Firestore จริง (เรียกเมื่อ cache ไม่มีหรือหมดอายุ)
     *
     * @param window ค่า window ชนิด int ที่เมธอดรับมา
     * @return ข้อมูลภาพรวมผลงานของกิลด์
     */
    private PerformanceOverview loadOverview(int window) {
        List<CompetitionRound> rounds = performance.rounds();
        List<Integer> scoreRounds = rounds.stream().map(CompetitionRound::roundNo)
                .skip(Math.max(0, rounds.size() - window)).toList();
        List<MemberSummary> active = members.listActive();
        Set<String> activeIds = active.stream().map(MemberSummary::memberId).collect(Collectors.toSet());
        Map<String, List<RoundScore>> scoresByMember = new HashMap<>();
        if (!scoreRounds.isEmpty()) {
            for (ScoreEntry entry : performance.scoresForRounds(scoreRounds)) {
                if (!activeIds.contains(entry.memberId())) continue;
                scoresByMember.computeIfAbsent(entry.memberId(), key -> new ArrayList<>()).add(entry.toRoundScore());
            }
        }
        Map<String, DonationRecord> donations = performance.latestDonations();
        List<MemberPerformance> result = active.stream().map(member -> new MemberPerformance(member.memberId(),
                member.gameName(), member.nickname(), sorted(scoresByMember.getOrDefault(member.memberId(), List.of())),
                donations.get(member.memberId()))).toList();
        return new PerformanceOverview(performance.threshold(), rounds, scoreRounds, result);
    }

    /**
     * คืนรายการรอบทั้งหมดพร้อมคะแนนเกณฑ์ผ่าน
     *
     * @return ข้อมูลรอบการแข่งขัน
     */
    public LeagueRoundsAndPassThreshold roundsInfo() {
        return caches.get(ApiReadCaches.Key.PERFORMANCE, "rounds",
                () -> new LeagueRoundsAndPassThreshold(performance.threshold(), performance.rounds()));
    }

    /**
     * Every recorded round for one active member, oldest first.
     *
     * @param memberIdPath ค่า memberIdPath ชนิด String ที่เมธอดรับมา
     * @return รายการคะแนนของรอบ
     */
    public List<RoundScore> memberScores(String memberIdPath) {
        String memberId = LeaguePerformanceRequestValidator.memberId(memberIdPath);
        return caches.get(ApiReadCaches.Key.PERFORMANCE, "scores:" + memberId, () -> {
            requireActiveMember(memberId);
            return sorted(performance.scoresForMember(memberId).stream().map(ScoreEntry::toRoundScore).toList());
        });
    }

    /**
     * คืนประวัติยอดบริจาคของสมาชิกที่ยังอยู่ ถ้าไม่ใช่สมาชิกที่ยังอยู่จะ not found
     *
     * @param memberIdPath ค่า memberIdPath ชนิด String ที่เมธอดรับมา
     * @return ประวัติยอดบริจาค
     */
    public DonationHistory donationHistory(String memberIdPath) {
        String memberId = LeaguePerformanceRequestValidator.memberId(memberIdPath);
        return caches.get(ApiReadCaches.Key.PERFORMANCE, "donations:" + memberId, () -> {
            requireActiveMember(memberId);
            return performance.donationHistory(memberId);
        });
    }

    /**
     * League table of one round (default: the newest round with any entry among active members; the newest round when
     * nothing is recorded yet). Ranks and movement follow {@link LeagueStandingsCalculator}; 404 when there are no rounds or the round is missing.
     * @param roundNo เลขรอบการแข่งขัน
     * @return ตารางอันดับของรอบ
     */
    public RoundStandings standings(Integer roundNo) {
        if (roundNo != null && (roundNo < 1 || roundNo > LeaguePerformanceRequestValidator.MAX_ROUND_NO)) throw new InvalidRequestException();
        return caches.get(ApiReadCaches.Key.PERFORMANCE, "standings:" + (roundNo == null ? "latest" : roundNo),
                () -> loadStandings(roundNo));
    }

    /**
     * อ่านข้อมูลที่ใช้จัดอันดับจาก Firestore (เรียกเมื่อ cache ไม่มีหรือหมดอายุ)
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @return ตารางอันดับของรอบ
     */
    private RoundStandings loadStandings(Integer roundNo) {
        List<CompetitionRound> rounds = performance.rounds();
        if (rounds.isEmpty()) throw new ResourceNotFoundException();
        List<MemberSummary> active = members.listActive();
        Set<String> activeIds = active.stream().map(MemberSummary::memberId).collect(Collectors.toSet());
        int index = -1;
        List<ScoreEntry> current = null;
        if (roundNo != null) {
            for (int i = 0; i < rounds.size(); i++) if (rounds.get(i).roundNo() == roundNo) index = i;
            if (index < 0) throw new ResourceNotFoundException();
        } else {
            // Newest round that has any entry for an active member; usually the first or second query.
            for (int i = rounds.size() - 1; i >= 0 && index < 0; i--) {
                List<ScoreEntry> scores = performance.scoresForRounds(List.of(rounds.get(i).roundNo()));
                if (scores.stream().anyMatch(entry -> activeIds.contains(entry.memberId()))) { index = i; current = scores; }
            }
            if (index < 0) { index = rounds.size() - 1; current = List.of(); }
        }
        CompetitionRound round = rounds.get(index);
        CompetitionRound previous = index > 0 ? rounds.get(index - 1) : null;
        List<ScoreEntry> previousScores = List.of();
        if (current == null) {
            List<Integer> wanted = previous == null ? List.of(round.roundNo()) : List.of(previous.roundNo(), round.roundNo());
            List<ScoreEntry> both = performance.scoresForRounds(wanted);
            current = both.stream().filter(entry -> entry.roundNo() == round.roundNo()).toList();
            previousScores = previous == null ? List.of() : both.stream().filter(entry -> entry.roundNo() == previous.roundNo()).toList();
        } else if (previous != null) {
            previousScores = performance.scoresForRounds(List.of(previous.roundNo()));
        }
        return LeagueStandingsCalculator.compute(round, previous, performance.threshold(), active, current, previousScores);
    }

    /**
     * ประวัติการแก้คะแนนของรอบ (ADMIN เท่านั้น ตรวจซ้ำแม้ path จะถูกกันด้วย security แล้ว) ใหม่สุดก่อน
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param roundNoPath ค่า roundNoPath ชนิด String ที่เมธอดรับมา
     * @return รายการรายการแก้คะแนน
     */
    public List<ScoreHistoryEntry> scoreHistory(UserProfile actor, String roundNoPath) {
        AdminPermissionCheck.require(actor);
        return performance.scoreHistory(LeaguePerformanceRequestValidator.roundNo(roundNoPath));
    }

    /**
     * สร้างรอบใหม่ ตรวจว่าเป็น ADMIN และตรวจข้อมูลที่ส่งมาก่อนบันทึก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param body ข้อมูลที่รับมา ได้แก่ เลขรอบ (roundNo) และวันที่แข่ง (date)
     * @return ข้อมูลรอบการแข่งขัน
     */
    public CompetitionRound createRound(UserProfile actor, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        CompetitionRound round = LeaguePerformanceRequestValidator.roundCreate(body);
        try {
            return performance.createRound(round, actor.uid());
        } finally {
            caches.performanceChanged(); // ล้างแม้ล้มเหลว เพราะ timeout อาจเกิดหลัง commit แล้ว
        }
    }

    /**
     * แก้วันที่ของรอบ ตรวจว่าเป็น ADMIN และตรวจเลขรอบกับข้อมูลก่อนบันทึก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param roundNoPath ค่า roundNoPath ชนิด String ที่เมธอดรับมา
     * @param body ข้อมูลที่รับมา ได้แก่ วันที่แข่งใหม่ (date)
     * @return ข้อมูลรอบการแข่งขัน
     */
    public CompetitionRound updateRound(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        int roundNo = LeaguePerformanceRequestValidator.roundNo(roundNoPath);
        String date = LeaguePerformanceRequestValidator.roundPatch(body);
        try {
            return performance.updateRoundDate(roundNo, date, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /**
     * บันทึกคะแนนหลายรายการของรอบนั้น ตรวจว่าเป็น ADMIN และตรวจข้อมูลก่อนบันทึก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param roundNoPath ค่า roundNoPath ชนิด String ที่เมธอดรับมา
     * @param body ข้อมูลที่รับมา ได้แก่ รายการคะแนนที่จะบันทึก (entries)
     */
    public void saveScores(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        int roundNo = LeaguePerformanceRequestValidator.roundNo(roundNoPath);
        List<LeaguePerformanceRequestValidator.ScoreWrite> entries = LeaguePerformanceRequestValidator.scores(body);
        try {
            performance.saveScores(roundNo, entries, actor.uid(), actor.username());
        } finally {
            caches.performanceChanged();
        }
    }

    /**
     * เพิ่มยอดบริจาคสะสมให้สมาชิก ตรวจว่าเป็น ADMIN และตรวจข้อมูลก่อนบันทึก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param memberIdPath ค่า memberIdPath ชนิด String ที่เมธอดรับมา
     * @param body ข้อมูลที่รับมา ได้แก่ ยอดบริจาคสะสม (total) และวันที่บันทึก (recordedOn)
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    public DonationRecord addDonation(UserProfile actor, String memberIdPath, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        String memberId = LeaguePerformanceRequestValidator.memberId(memberIdPath);
        DonationRecord donation = LeaguePerformanceRequestValidator.donation(body);
        try {
            return performance.addDonation(memberId, donation, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /**
     * บันทึกคะแนนเกณฑ์ผ่าน ตรวจว่าเป็น ADMIN และตรวจค่าก่อนบันทึก
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param body ข้อมูลที่รับมา ได้แก่ คะแนนขั้นต่ำที่จะผ่าน (passThreshold)
     * @return จำนวนเต็ม
     */
    public int saveThreshold(UserProfile actor, Map<String, Object> body) {
        AdminPermissionCheck.require(actor);
        int threshold = LeaguePerformanceRequestValidator.threshold(body);
        try {
            return performance.saveThreshold(threshold, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /**
     * ยืนยันว่าเป็นสมาชิกที่ยังอยู่ ถ้าไม่ใช่โยน ResourceNotFoundException (ผลที่ error ไม่ถูกเก็บใน cache)
     *
     * @param memberId รหัสสมาชิก
     */
    private void requireActiveMember(String memberId) {
        if (!performance.memberIsActive(memberId)) throw new ResourceNotFoundException();
    }

    /**
     * เรียงคะแนนตามเลขรอบจากน้อยไปมาก
     *
     * @param scores ค่า scores ชนิด {@code List<RoundScore>} ที่เมธอดรับมา
     * @return รายการคะแนนของรอบ
     */
    private static List<RoundScore> sorted(List<RoundScore> scores) {
        return scores.stream().sorted(Comparator.comparingInt(RoundScore::roundNo)).toList();
    }
}
