package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.StandingEntry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LeagueStandingsCalculatorTest {
    static final CompetitionRound R7 = new CompetitionRound(7, "2026-11-01");
    static final CompetitionRound R8 = new CompetitionRound(8, "2026-11-08");
    static final List<MemberSummary> ACTIVE = List.of(member("a", "Alpha"), member("b", "Bravo"), member("c", "Charlie"),
            member("d", "Delta"), member("e", "Echo"));

    /**
     * ส่งผลจาก member กลับให้ส่วนที่เรียกใช้
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @param name ชื่อที่จะนำไปใช้
     * @return ข้อมูลสรุปของสมาชิก
     */
    static MemberSummary member(String id, String name) { return new MemberSummary(id, name, null, true, 0); }
    /**
     * ส่งผลจาก score กลับให้ส่วนที่เรียกใช้
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @param round ค่า round ชนิด int ที่เมธอดรับมา
     * @param value ค่า value ชนิด int ที่เมธอดรับมา
     * @return ค่าชนิด ScoreEntry
     */
    static ScoreEntry score(String id, int round, int value) { return new ScoreEntry(id, round, ScoreKind.SCORE, value); }
    /**
     * ส่งผลจาก kind กลับให้ส่วนที่เรียกใช้
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @param round ค่า round ชนิด int ที่เมธอดรับมา
     * @param kind ค่า kind ชนิด ScoreKind ที่เมธอดรับมา
     * @return ค่าชนิด ScoreEntry
     */
    static ScoreEntry kind(String id, int round, ScoreKind kind) { return new ScoreEntry(id, round, kind, null); }
    /**
     * เรียก standings.entries แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param standings ตารางอันดับของรอบ ที่ส่งเข้าเมธอด
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด StandingEntry
     */
    static StandingEntry entry(RoundStandings standings, String id) {
        return standings.entries().stream().filter(item -> item.memberId().equals(id)).findFirst().orElseThrow();
    }

    /** ทดสอบกรณี tiesShareARankAndTheNextRankSkipsZeroIsRankedOtherStatesAreNot */
    @Test
    void tiesShareARankAndTheNextRankSkipsZeroIsRankedOtherStatesAreNot() {
        RoundStandings standings = LeagueStandingsCalculator.compute(R8, R7, 230, ACTIVE, List.of(score("a", 8, 500), score("b", 8, 500),
                score("c", 8, 0), kind("d", 8, ScoreKind.NO_SCORE), kind("e", 8, ScoreKind.ABSENT)), List.of());
        assertEquals(1, entry(standings, "a").rank());
        assertEquals(1, entry(standings, "b").rank());
        assertEquals(3, entry(standings, "c").rank(), "0 is a number and gets a rank after the tie (1, 1, 3)");
        assertNull(entry(standings, "d").rank());
        assertNull(entry(standings, "e").rank());
        assertEquals(List.of("a", "b", "c", "d", "e"), standings.entries().stream().map(StandingEntry::memberId).toList());
        assertTrue(standings.complete());
        assertEquals(5, standings.recorded());
        assertEquals(0, standings.notRecorded());
        assertEquals(2, standings.passed(), "0 fails the threshold; NO_SCORE and ABSENT never pass");
        assertEquals(1, standings.noScore());
        assertEquals(1, standings.absent());
    }

    /** ทดสอบกรณี movementOnlyWhenBothRoundsAreCompleteAndBothScoresAreNumbers */
    @Test
    void movementOnlyWhenBothRoundsAreCompleteAndBothScoresAreNumbers() {
        List<ScoreEntry> previous = List.of(score("a", 7, 100), score("b", 7, 300), score("c", 7, 200),
                kind("d", 7, ScoreKind.NO_SCORE), score("e", 7, 50));
        List<ScoreEntry> current = List.of(score("a", 8, 400), score("b", 8, 300), score("c", 8, 200),
                score("d", 8, 900), kind("e", 8, ScoreKind.ABSENT));
        RoundStandings standings = LeagueStandingsCalculator.compute(R8, R7, 230, ACTIVE, current, previous);
        StandingEntry a = entry(standings, "a");
        assertEquals(2, a.rank(), "d 900 is first");
        assertEquals(3, a.previousRank());
        assertEquals(1, a.rankChange(), "3rd to 2nd is up 1");
        assertEquals(300, a.scoreChange());
        assertEquals(-2, entry(standings, "b").rankChange(), "1st to 3rd (900 and 400 are higher now) is down 2");
        assertEquals(0, entry(standings, "b").scoreChange());
        assertNull(entry(standings, "d").rankChange(), "no number last round");
        assertNull(entry(standings, "e").rankChange(), "no number this round");
        assertEquals(7, standings.previousRoundNo());
    }

    /** ทดสอบกรณี anIncompleteRoundStillRanksButShowsNoMovement */
    @Test
    void anIncompleteRoundStillRanksButShowsNoMovement() {
        List<ScoreEntry> previous = List.of(score("a", 7, 1), score("b", 7, 2), score("c", 7, 3), score("d", 7, 4), score("e", 7, 5));
        RoundStandings provisional = LeagueStandingsCalculator.compute(R8, R7, 230, ACTIVE, List.of(score("a", 8, 900), score("b", 8, 800)), previous);
        assertFalse(provisional.complete());
        assertTrue(provisional.previousComplete());
        assertEquals(3, provisional.notRecorded());
        assertEquals(1, entry(provisional, "a").rank());
        assertNull(entry(provisional, "a").rankChange());
        assertNull(entry(provisional, "c").kind(), "not recorded is null, not NO_SCORE");

        List<ScoreEntry> full = List.of(score("a", 8, 1), score("b", 8, 2), score("c", 8, 3), score("d", 8, 4), score("e", 8, 5));
        RoundStandings previousIncomplete = LeagueStandingsCalculator.compute(R8, R7, 230, ACTIVE, full, previous.subList(0, 4));
        assertTrue(previousIncomplete.complete());
        assertFalse(previousIncomplete.previousComplete());
        assertTrue(previousIncomplete.entries().stream().allMatch(item -> item.rankChange() == null && item.scoreChange() == null));
    }

    /** ทดสอบกรณี membersWhoLeftAndOtherRoundsAreIgnoredAndTheFirstRoundHasNoPrevious */
    @Test
    void membersWhoLeftAndOtherRoundsAreIgnoredAndTheFirstRoundHasNoPrevious() {
        RoundStandings standings = LeagueStandingsCalculator.compute(R7, null, 230, ACTIVE.subList(0, 2),
                List.of(score("a", 7, 10), score("gone", 7, 999), score("b", 6, 999)), List.of());
        assertEquals(2, standings.activeMembers());
        assertEquals(1, entry(standings, "a").rank(), "the departed member's 999 does not push anyone down");
        assertNull(entry(standings, "b").kind(), "a score from round 6 is not round 7");
        assertNull(standings.previousRoundNo());
        assertFalse(standings.previousComplete());
    }
}
