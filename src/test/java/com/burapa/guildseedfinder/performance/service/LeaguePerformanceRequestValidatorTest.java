package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class LeaguePerformanceRequestValidatorTest {
    /** ทดสอบกรณี dateAcceptsOnlyFourDigitYearIsoDates */
    @Test
    void dateAcceptsOnlyFourDigitYearIsoDates() {
        assertEquals("2026-09-20", LeaguePerformanceRequestValidator.date("2026-09-20"));
        for (String bad : new String[] {"+10000-01-01", "-0001-01-01", "12026-01-01", "2026-9-2", "2026-02-30"})
            assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.date(bad), bad);
    }

    /** ทดสอบกรณี roundNeedsNumberAndRealIsoDate */
    @Test
    void roundNeedsNumberAndRealIsoDate() {
        assertEquals(new CompetitionRound(7, "2026-11-01"), LeaguePerformanceRequestValidator.roundCreate(Map.of("roundNo", 7, "date", "2026-11-01")));
        assertEquals(new CompetitionRound(8, "2026-11-08"), LeaguePerformanceRequestValidator.roundCreate(Map.of("roundNo", 8.0, "date", "2026-11-08")));
        for (Map<String, Object> bad : List.<Map<String, Object>>of(Map.of("roundNo", 0, "date", "2026-11-01"),
                Map.of("roundNo", 7.5, "date", "2026-11-01"), Map.of("roundNo", "7", "date", "2026-11-01"),
                Map.of("roundNo", 7, "date", "2026-02-30"), Map.of("roundNo", 7, "date", "1/11/2026"),
                Map.of("roundNo", 7), Map.of("roundNo", 7, "date", "2026-11-01", "extra", true)))
            assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.roundCreate(bad), bad.toString());
    }

    /** ทดสอบกรณี scoreZeroNoScoreAbsentAndClearStayDistinct */
    @Test
    void scoreZeroNoScoreAbsentAndClearStayDistinct() {
        List<LeaguePerformanceRequestValidator.ScoreWrite> entries = LeaguePerformanceRequestValidator.scores(Map.of("entries", List.of(
                Map.of("memberId", "m-1", "kind", "SCORE", "score", 0),
                Map.of("memberId", "m-2", "kind", "NO_SCORE"),
                nullScore("m-3", "ABSENT"),
                Map.of("memberId", "m-4", "kind", "CLEAR"),
                Map.of("memberId", "m-5", "kind", "SCORE", "score", 1098))));
        assertEquals(new LeaguePerformanceRequestValidator.ScoreWrite("m-1", ScoreKind.SCORE, 0), entries.get(0));
        assertEquals(new LeaguePerformanceRequestValidator.ScoreWrite("m-2", ScoreKind.NO_SCORE, null), entries.get(1));
        assertEquals(new LeaguePerformanceRequestValidator.ScoreWrite("m-3", ScoreKind.ABSENT, null), entries.get(2));
        assertEquals(new LeaguePerformanceRequestValidator.ScoreWrite("m-4", null, null), entries.get(3));
        assertEquals(1098, entries.get(4).score());
    }

    /** ทดสอบกรณี invalidScoreEntriesAreRejected */
    @Test
    void invalidScoreEntriesAreRejected() {
        List<Object> bad = List.of(
                Map.of("memberId", "m-1", "kind", "SCORE"),
                Map.of("memberId", "m-1", "kind", "SCORE", "score", -1),
                Map.of("memberId", "m-1", "kind", "SCORE", "score", 12.5),
                Map.of("memberId", "m-1", "kind", "NO_SCORE", "score", 10),
                Map.of("memberId", "m-1", "kind", "CLEAR", "score", 10),
                Map.of("memberId", "m-1", "kind", "LATE"),
                Map.of("memberId", "../x", "kind", "ABSENT"),
                Map.of("memberId", "m-1", "kind", "ABSENT", "note", "x"));
        for (Object entry : bad)
            assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.scores(Map.of("entries", List.of(entry))), entry.toString());
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.scores(Map.of("entries", List.of())));
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.scores(Map.of("entries", List.of(
                Map.of("memberId", "m-1", "kind", "ABSENT"), Map.of("memberId", "m-1", "kind", "NO_SCORE")))));
    }

    /** ทดสอบกรณี donationIsAWholeCumulativeTotalWithDate */
    @Test
    void donationIsAWholeCumulativeTotalWithDate() {
        assertEquals(new DonationRecord(6980, "2026-10-25"), LeaguePerformanceRequestValidator.donation(Map.of("total", 6980, "recordedOn", "2026-10-25")));
        assertEquals(1_000_000_000_000L, LeaguePerformanceRequestValidator.donation(Map.of("total", BigInteger.valueOf(1_000_000_000_000L), "recordedOn", "2026-10-25")).total());
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.donation(Map.of("total", -1, "recordedOn", "2026-10-25")));
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.donation(Map.of("total", 10.5, "recordedOn", "2026-10-25")));
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.donation(Map.of("total", 10)));
    }

    /** ทดสอบกรณี thresholdAndWindowBounds */
    @Test
    void thresholdAndWindowBounds() {
        assertEquals(230, LeaguePerformanceRequestValidator.threshold(Map.of("passThreshold", 230)));
        assertEquals(0, LeaguePerformanceRequestValidator.threshold(Map.of("passThreshold", 0)));
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.threshold(Map.of("passThreshold", -5)));
        assertEquals(6, LeaguePerformanceRequestValidator.recentRounds(null));
        assertEquals(40, LeaguePerformanceRequestValidator.recentRounds(40));
        assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.recentRounds(0));
        assertEquals(12, LeaguePerformanceRequestValidator.roundNo("12"));
        for (String bad : new String[]{"0", "07", "-1", "1e2", "", "1000001"})
            assertThrows(InvalidRequestException.class, () -> LeaguePerformanceRequestValidator.roundNo(bad), bad);
    }

    /** ทดสอบกรณี latestDonationIsTheNewestSnapshotNeverASum */
    @Test
    void latestDonationIsTheNewestSnapshotNeverASum() {
        DonationRecord october4 = new DonationRecord(3330, "2026-10-04");
        DonationRecord october11 = new DonationRecord(4710, "2026-10-11");
        DonationRecord october25 = new DonationRecord(6980, "2026-10-25");
        DonationRecord latest = null;
        for (DonationRecord record : List.of(october4, october25, october11)) latest = LatestMemberDonation.choose(latest, record);
        // Recorded out of order: the 25 Oct snapshot stays latest and nothing is added up (3330 + 4710 + 6980).
        assertEquals(october25, latest);
        DonationRecord sameDayFix = new DonationRecord(6900, "2026-10-25");
        assertEquals(sameDayFix, LatestMemberDonation.choose(october25, sameDayFix));
    }

    /**
     * ส่งผลจาก nullScore กลับให้ส่วนที่เรียกใช้
     *
     * @param memberId รหัสสมาชิก
     * @param kind ค่า kind ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    private static Map<String, Object> nullScore(String memberId, String kind) {
        HashMap<String,Object> map = new HashMap<String, Object>();
        map.put("memberId", memberId); map.put("kind", kind); map.put("score", null);
        return map;
    }
}
