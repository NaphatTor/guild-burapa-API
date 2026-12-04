package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.StandingEntry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Pure ranking rules (no Firestore), so they are tested directly. */
final class LeagueStandingsCalculator {
    /** ซ่อน constructor เพราะเป็นคลาส utility */
    private LeagueStandingsCalculator() {}

    /**
     * Builds the table for {@code round}. Only active members count; entries of members who left are ignored.
     * Rank: 1 + number of higher scores among numeric results (0 is a number), so ties share a rank (1, 1, 3).
     * @param round ข้อมูลรอบการแข่งขัน ที่ส่งเข้าเมธอด
     * @param previous ข้อมูลรอบการแข่งขัน ที่ส่งเข้าเมธอด
     * @param threshold ค่า threshold ชนิด int ที่เมธอดรับมา
     * @param active สถานะเปิดใช้งาน
     * @param currentScores ค่า currentScores ชนิด {@code List<ScoreEntry>} ที่เมธอดรับมา
     * @param previousScores ค่า previousScores ชนิด {@code List<ScoreEntry>} ที่เมธอดรับมา
     * @return ตารางอันดับของรอบ
     */
    static RoundStandings compute(CompetitionRound round, CompetitionRound previous, int threshold, List<MemberSummary> active,
                                  List<ScoreEntry> currentScores, List<ScoreEntry> previousScores) {
        Map<String, ScoreEntry> current = byMember(round.roundNo(), currentScores);
        Map<String, ScoreEntry> before = previous == null ? Map.of() : byMember(previous.roundNo(), previousScores);
        Map<String, Integer> ranks = ranks(active, current);
        Map<String, Integer> previousRanks = ranks(active, before);
        boolean complete = active.stream().allMatch(member -> current.containsKey(member.memberId()));
        boolean previousComplete = previous != null && active.stream().allMatch(member -> before.containsKey(member.memberId()));
        int recorded = 0, passed = 0, noScore = 0, absent = 0;
        ArrayList<StandingEntry> entries = new ArrayList<>();
        for (MemberSummary member : active) {
            ScoreEntry now = current.get(member.memberId());
            ScoreEntry then = before.get(member.memberId());
            if (now != null) {
                recorded++;
                if (now.kind() == ScoreKind.SCORE && now.score() >= threshold) passed++;
                if (now.kind() == ScoreKind.NO_SCORE) noScore++;
                if (now.kind() == ScoreKind.ABSENT) absent++;
            }
            Integer rank = ranks.get(member.memberId());
            Integer previousRank = previousRanks.get(member.memberId());
            boolean comparable = complete && previousComplete && rank != null && previousRank != null;
            entries.add(new StandingEntry(member.memberId(), member.gameName(), member.nickname(),
                    now == null ? null : now.kind(), now == null ? null : now.score(), rank,
                    then == null ? null : then.kind(), then == null ? null : then.score(), previousRank,
                    comparable ? previousRank - rank : null, comparable ? now.score() - then.score() : null));
        }
        entries.sort(Comparator.comparing((StandingEntry entry) -> entry.rank() == null)
                .thenComparing(entry -> entry.rank() == null ? 0 : entry.rank())
                .thenComparing(StandingEntry::gameName).thenComparing(StandingEntry::memberId));
        return new RoundStandings(round.roundNo(), round.date(), previous == null ? null : previous.roundNo(),
                previous == null ? null : previous.date(), complete, previousComplete, threshold, active.size(), recorded,
                active.size() - recorded, passed, noScore, absent, List.copyOf(entries));
    }

    /**
     * คะแนนของรอบนั้นแยกตาม memberId (กันข้อมูลรอบอื่นหลุดเข้ามา)
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @param scores ค่า scores ชนิด {@code List<ScoreEntry>} ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, ScoreEntry>}
     */
    private static Map<String, ScoreEntry> byMember(int roundNo, List<ScoreEntry> scores) {
        HashMap<String, ScoreEntry> result = new HashMap<>();
        for (ScoreEntry entry : scores) if (entry.roundNo() == roundNo) result.put(entry.memberId(), entry);
        return result;
    }

    /**
     * อันดับแบบแข่งขัน (1, 1, 3) เฉพาะสมาชิกที่ยังอยู่และมีคะแนนตัวเลข
     *
     * @param active สถานะเปิดใช้งาน
     * @param scores ค่า scores ชนิด {@code Map<String, ScoreEntry>} ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Integer>}
     */
    private static Map<String, Integer> ranks(List<MemberSummary> active, Map<String, ScoreEntry> scores) {
        List<Integer> numbers = active.stream().map(member -> scores.get(member.memberId()))
                .filter(entry -> entry != null && entry.kind() == ScoreKind.SCORE).map(ScoreEntry::score).toList();
        HashMap<String, Integer> result = new HashMap<>();
        for (MemberSummary member : active) {
            ScoreEntry entry = scores.get(member.memberId());
            if (entry == null || entry.kind() != ScoreKind.SCORE) continue;
            int higher = (int) numbers.stream().filter(value -> value > entry.score()).count();
            result.put(member.memberId(), higher + 1);
        }
        return result;
    }
}
