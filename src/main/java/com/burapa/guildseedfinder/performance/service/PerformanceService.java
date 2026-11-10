package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.MemberPerformance;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.RoundsInfo;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PerformanceService {
    private final PerformanceDao performance;
    private final MemberService members;
    private final ReadCaches caches;

    /** สร้างโดยปิด cache ใช้กับโค้ดที่สร้าง service เองโดยไม่ผ่าน Spring (เช่นเทสต์) */
    public PerformanceService(PerformanceDao performance, MemberService members) {
        this(performance, members, ReadCaches.disabled());
    }

    /** รับ DAO ผลงาน MemberService และ cache ของการอ่าน (dependency injection) */
    @Autowired
    public PerformanceService(PerformanceDao performance, MemberService members, ReadCaches caches) {
        this.performance = performance;
        this.members = members;
        this.caches = caches;
    }

    /**
     * Active members only: anyone who left is left out of the list, while their stored history stays untouched.
     * Scores are returned for the newest {@code recentRounds} rounds.
     */
    public PerformanceOverview overview(Integer recentRounds) {
        int window = PerformanceRequests.recentRounds(recentRounds);
        // แยก cache ตามจำนวนรอบที่ขอ เพราะแต่ละค่าได้ชุดคะแนนต่างกัน
        return caches.get(ReadCaches.Key.PERFORMANCE, "overview:" + window, () -> loadOverview(window));
    }

    /** อ่าน overview จาก Firestore จริง (เรียกเมื่อ cache ไม่มีหรือหมดอายุ) */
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

    /** คืนรายการรอบทั้งหมดพร้อมคะแนนเกณฑ์ผ่าน */
    public RoundsInfo roundsInfo() {
        return caches.get(ReadCaches.Key.PERFORMANCE, "rounds",
                () -> new RoundsInfo(performance.threshold(), performance.rounds()));
    }

    /** Every recorded round for one active member, oldest first. */
    public List<RoundScore> memberScores(String memberIdPath) {
        String memberId = PerformanceRequests.memberId(memberIdPath);
        return caches.get(ReadCaches.Key.PERFORMANCE, "scores:" + memberId, () -> {
            requireActiveMember(memberId);
            return sorted(performance.scoresForMember(memberId).stream().map(ScoreEntry::toRoundScore).toList());
        });
    }

    /** คืนประวัติยอดบริจาคของสมาชิกที่ยังอยู่ ถ้าไม่ใช่สมาชิกที่ยังอยู่จะ not found */
    public DonationHistory donationHistory(String memberIdPath) {
        String memberId = PerformanceRequests.memberId(memberIdPath);
        return caches.get(ReadCaches.Key.PERFORMANCE, "donations:" + memberId, () -> {
            requireActiveMember(memberId);
            return performance.donationHistory(memberId);
        });
    }

    /** สร้างรอบใหม่ ตรวจว่าเป็น ADMIN และตรวจข้อมูลที่ส่งมาก่อนบันทึก */
    public CompetitionRound createRound(UserProfile actor, Map<String, Object> body) {
        requireAdmin(actor);
        CompetitionRound round = PerformanceRequests.roundCreate(body);
        try {
            return performance.createRound(round, actor.uid());
        } finally {
            caches.performanceChanged(); // ล้างแม้ล้มเหลว เพราะ timeout อาจเกิดหลัง commit แล้ว
        }
    }

    /** แก้วันที่ของรอบ ตรวจว่าเป็น ADMIN และตรวจเลขรอบกับข้อมูลก่อนบันทึก */
    public CompetitionRound updateRound(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        requireAdmin(actor);
        int roundNo = PerformanceRequests.roundNo(roundNoPath);
        String date = PerformanceRequests.roundPatch(body);
        try {
            return performance.updateRoundDate(roundNo, date, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /** บันทึกคะแนนหลายรายการของรอบนั้น ตรวจว่าเป็น ADMIN และตรวจข้อมูลก่อนบันทึก */
    public void saveScores(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        requireAdmin(actor);
        int roundNo = PerformanceRequests.roundNo(roundNoPath);
        List<com.burapa.guildseedfinder.performance.service.PerformanceRequests.ScoreWrite> entries = PerformanceRequests.scores(body);
        try {
            performance.saveScores(roundNo, entries, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /** เพิ่มยอดบริจาคสะสมให้สมาชิก ตรวจว่าเป็น ADMIN และตรวจข้อมูลก่อนบันทึก */
    public DonationRecord addDonation(UserProfile actor, String memberIdPath, Map<String, Object> body) {
        requireAdmin(actor);
        String memberId = PerformanceRequests.memberId(memberIdPath);
        DonationRecord donation = PerformanceRequests.donation(body);
        try {
            return performance.addDonation(memberId, donation, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /** บันทึกคะแนนเกณฑ์ผ่าน ตรวจว่าเป็น ADMIN และตรวจค่าก่อนบันทึก */
    public int saveThreshold(UserProfile actor, Map<String, Object> body) {
        requireAdmin(actor);
        int threshold = PerformanceRequests.threshold(body);
        try {
            return performance.saveThreshold(threshold, actor.uid());
        } finally {
            caches.performanceChanged();
        }
    }

    /** ยืนยันว่าเป็นสมาชิกที่ยังอยู่ ถ้าไม่ใช่โยน ResourceNotFoundException (ผลที่ error ไม่ถูกเก็บใน cache) */
    private void requireActiveMember(String memberId) {
        if (!performance.memberIsActive(memberId)) throw new ResourceNotFoundException();
    }

    /** เรียงคะแนนตามเลขรอบจากน้อยไปมาก */
    private static List<RoundScore> sorted(List<RoundScore> scores) {
        return scores.stream().sorted(Comparator.comparingInt(RoundScore::roundNo)).toList();
    }

    /** ยอมให้ผ่านเฉพาะ ADMIN ที่ active ไม่เช่นนั้นโยน AccessDeniedException */
    static void requireAdmin(UserProfile actor) {
        if (actor == null || !actor.active() || actor.role() != UserRole.ADMIN)
            throw new AccessDeniedException("Administrator access is required.");
    }
}
