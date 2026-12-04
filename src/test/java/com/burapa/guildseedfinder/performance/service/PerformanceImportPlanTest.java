package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Synthetic CSV shaped like the guild sheet export (title, threshold, dates, header, members, summary). */
class PerformanceImportPlanTest {
    static final String MASTER = String.join("\n",
            "ตารางรวมสมาชิกกิลด์ – synthetic,,,,,,,,,",
            "เกณฑ์คะแนนขั้นต่ำต่อรอบ,,,230,← แก้ค่านี้ได้,,,,,",
            ",,,,20-ก.ย.-69,27-ก.ย.-69,4-ต.ค.-69,,,",
            "ลำดับ,server,ชื่อสมาชิกปัจจุบัน,สถานะ,\"คะแนน\nรอบ 1\",คะแนน รอบ 2,คะแนน รอบ 3,คะแนน รอบ 4,\"บริจาครอบ 3 (สะสม)\",หมายเหตุ",
            "1,13,Fixture Alpha,ปกติ,\"1,098\",0,ไม่มีคะแนน,,\"3,110\",note with, comma",
            "2,27,Fixture Beta,สมาชิกใหม่,-,-,229,,70,",
            "3,,Fixture Gone,ออก/พ้นสภาพ,10,20,30,,,",
            "4,30,Fixture Skip,ปกติ,300,300,300,,,",
            ",,,,,,,,,",
            "สรุปภาพรวมสถานะ,,,,,,,,,",
            ",,ปกติ,16,,,,,,");
    static final String DONATIONS = String.join("\n",
            "ตาราง,,,,,,",
            "ลำดับ,server,ชื่อสมาชิกปัจจุบัน,สถานะ,บริจาค รอบ 3 (สะสม),บริจาค รอบ 4 (สะสม),บริจาครอบ 6 (25 ต.ค. 69)",
            ",13,Fixture Alpha,ปกติ,\"3,110\",\"4,920\",\"6,650\"",
            ",27,Fixture Beta,สมาชิกใหม่,-,-,70",
            ",,,,,,",
            ",,Fixture Gone,ออก/พ้นสภาพ,160,350,-");

    /**
     * ส่งผลจาก members กลับให้ส่วนที่เรียกใช้
     *
     * @param alpha ค่า alpha ชนิด String ที่เมธอดรับมา
     * @param beta ค่า beta ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
     */
    static Map<String, String> members(String alpha, String beta) {
        HashMap<String,String> map = new HashMap<String, String>();
        map.put("Fixture Alpha", alpha); map.put("Fixture Beta", beta); map.put("Fixture Skip", null);
        return map;
    }
    static final Map<String, String> COLUMNS = columns();
    /**
     * ส่งผลจาก columns กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
     */
    static Map<String, String> columns() {
        HashMap<String,String> map = new HashMap<String, String>();
        map.put("บริจาค รอบ 3 (สะสม)", "2026-10-04"); map.put("บริจาค รอบ 4 (สะสม)", "2026-10-11");
        map.put("บริจาครอบ 6 (25 ต.ค. 69)", "2026-10-25");
        map.put("บริจาครอบ 3 (สะสม)", null); // Master's copy is skipped on purpose
        return map;
    }

    /** ทดสอบกรณี readsRoundsDatesAndAllScoreKindsAndSkipsDepartedAndEmptyRounds */
    @Test
    void readsRoundsDatesAndAllScoreKindsAndSkipsDepartedAndEmptyRounds() {
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER, DONATIONS, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertEquals(0, plan.errors(), plan.issues.toString());
        assertEquals(230, plan.sheetThreshold);
        // Round 4 has neither a date nor any value, so it is not created.
        assertEquals(List.of(new CompetitionRound(1, "2026-09-20"), new CompetitionRound(2, "2026-09-27"), new CompetitionRound(3, "2026-10-04")),
                List.copyOf(plan.rounds.values()));
        assertEquals(List.of(new LeaguePerformanceRequestValidator.ScoreWrite("alpha-id", ScoreKind.SCORE, 1098),
                new LeaguePerformanceRequestValidator.ScoreWrite("beta-id", ScoreKind.ABSENT, null)), plan.scores.get(1));
        assertEquals(new LeaguePerformanceRequestValidator.ScoreWrite("alpha-id", ScoreKind.SCORE, 0), plan.scores.get(2).getFirst());
        assertEquals(List.of(new LeaguePerformanceRequestValidator.ScoreWrite("alpha-id", ScoreKind.NO_SCORE, null),
                new LeaguePerformanceRequestValidator.ScoreWrite("beta-id", ScoreKind.SCORE, 229)), plan.scores.get(3));
        assertEquals(List.of("Fixture Gone"), plan.skippedDeparted);
        assertEquals(List.of("Fixture Skip"), plan.skippedByMapping);
        assertEquals(List.of("Fixture Alpha", "Fixture Beta"), plan.importedNames);
        assertTrue(plan.scores.values().stream().flatMap(List::stream).noneMatch(write -> write.memberId() == null));
    }

    /** ทดสอบกรณี roundNumbersOutsideTheReadableRangeAreErrorsNotWrittenData */
    @Test
    void roundNumbersOutsideTheReadableRangeAreErrorsNotWrittenData() {
        for (String bad : List.of("คะแนน รอบ 0", "คะแนน รอบ 100001")) {
            PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER.replace("คะแนน รอบ 3", bad), DONATIONS,
                    new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
            assertTrue(plan.issues.stream().anyMatch(issue -> issue.code().equals("ROUND_NO_OUT_OF_RANGE")), bad + " " + plan.issues);
            assertFalse(plan.rounds.keySet().stream().anyMatch(no -> no < 1 || no > 100_000), bad);
        }
        PerformanceImportPlan edge = PerformanceImportPlan.parse(MASTER.replace("คะแนน รอบ 3", "คะแนน รอบ 100000"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertTrue(edge.issues.stream().noneMatch(issue -> issue.code().equals("ROUND_NO_OUT_OF_RANGE")), edge.issues.toString());
    }

    /** ทดสอบกรณี scoresAndDonationsAboveWhatTheApiAcceptsAreErrors */
    @Test
    void scoresAndDonationsAboveWhatTheApiAcceptsAreErrors() {
        PerformanceImportPlan tooHighScore = PerformanceImportPlan.parse(MASTER.replace("\"1,098\"", "10000001"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertTrue(tooHighScore.issues.stream().anyMatch(issue -> issue.code().equals("SCORE_CELL_UNREADABLE")), tooHighScore.issues.toString());
        PerformanceImportPlan edgeScore = PerformanceImportPlan.parse(MASTER.replace("\"1,098\"", "10000000"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertEquals(0, edgeScore.errors(), edgeScore.issues.toString());
        PerformanceImportPlan tooHighDonation = PerformanceImportPlan.parse(MASTER, DONATIONS.replace("\"6,650\"", "1000000000001"),
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertTrue(tooHighDonation.issues.stream().anyMatch(issue -> issue.code().equals("DONATION_CELL_UNREADABLE")), tooHighDonation.issues.toString());
    }

    /** ทดสอบกรณี sameRoundNumberInTwoColumnsIsAnErrorNotASilentOverwrite */
    @Test
    void sameRoundNumberInTwoColumnsIsAnErrorNotASilentOverwrite() {
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER.replace("คะแนน รอบ 2", "คะแนน รอบ 1"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertTrue(plan.issues.stream().anyMatch(issue -> issue.code().equals("DUPLICATE_ROUND_COLUMN")), plan.issues.toString());
    }

    /** ทดสอบกรณี donationTabStatusCannotOverrideMasterForADepartedMember */
    @Test
    void donationTabStatusCannotOverrideMasterForADepartedMember() {
        // Master says Fixture Alpha left; the donation tab still says ปกติ. Master wins, so no donation is imported.
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER.replace("1,13,Fixture Alpha,ปกติ", "1,13,Fixture Alpha,ออก/พ้นสภาพ"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertNull(plan.donations.get("alpha-id"));
        assertEquals(List.of(new DonationRecord(70, "2026-10-25")), plan.donations.get("beta-id"));
    }

    /** ทดสอบกรณี headerWithNonBreakingSpaceIsStillRecognised */
    @Test
    void headerWithNonBreakingSpaceIsStillRecognised() {
        String nbsp = String.valueOf((char) 0xA0);
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER.replace("คะแนน รอบ 2", "คะแนน" + nbsp + "รอบ 2"), DONATIONS,
                new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertEquals(0, plan.errors(), plan.issues.toString());
        assertTrue(plan.rounds.containsKey(2), plan.rounds.toString());
    }

    /** ทดสอบกรณี donationsAreDatedSnapshotsNeverSummedAndConflictsAreErrors */
    @Test
    void donationsAreDatedSnapshotsNeverSummedAndConflictsAreErrors() {
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER, DONATIONS, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertEquals(List.of(new DonationRecord(3110, "2026-10-04"), new DonationRecord(4920, "2026-10-11"), new DonationRecord(6650, "2026-10-25")),
                plan.donations.get("alpha-id"));
        assertEquals(List.of(new DonationRecord(70, "2026-10-25")), plan.donations.get("beta-id"));
        // Two columns mapped to one date with different totals (Alpha: 3,110 vs 6,650) is an error, never a merge or a sum.
        HashMap<String,String> conflicting = new HashMap<>(COLUMNS); conflicting.put("บริจาครอบ 3 (สะสม)", "2026-10-25");
        PerformanceImportPlan conflict = PerformanceImportPlan.parse(MASTER, DONATIONS, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), conflicting));
        assertTrue(conflict.issues.stream().anyMatch(issue -> issue.code().equals("DONATION_CONFLICT_SAME_DATE")), conflict.issues.toString());
    }

    /** ทดสอบกรณี unmappedOrDoubleMappedMembersAreErrorsNeverGuesses */
    @Test
    void unmappedOrDoubleMappedMembersAreErrorsNeverGuesses() {
        HashMap<String,String> missing = new HashMap<String, String>(); missing.put("Fixture Alpha", "alpha-id");
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER, null, new PerformanceImportPlan.Mapping(missing, Map.of()));
        assertTrue(plan.issues.contains(new PerformanceImportPlan.Issue("error", "UNMAPPED_MEMBER", "Fixture Beta")));
        assertTrue(plan.issues.stream().noneMatch(issue -> issue.where().equals("Fixture Gone")), "departed members need no mapping");
        PerformanceImportPlan twice = PerformanceImportPlan.parse(MASTER, null, new PerformanceImportPlan.Mapping(members("same-id", "same-id"), Map.of()));
        assertTrue(twice.issues.stream().anyMatch(issue -> issue.code().equals("MEMBER_ID_MAPPED_TWICE")));
        PerformanceImportPlan badId = PerformanceImportPlan.parse(MASTER, null, new PerformanceImportPlan.Mapping(members("../x", "beta-id"), Map.of()));
        assertTrue(badId.issues.stream().anyMatch(issue -> issue.code().equals("INVALID_MEMBER_ID")));
    }

    /** ทดสอบกรณี thaiSheetDatesAndCells */
    @Test
    void thaiSheetDatesAndCells() {
        assertEquals("2026-10-25", PerformanceImportPlan.sheetDate("25-ต.ค.-69"));
        assertEquals("2026-11-01", PerformanceImportPlan.sheetDate("1-พ.ย.-2569"));
        assertEquals("2026-11-08", PerformanceImportPlan.sheetDate("2026-11-08"));
        assertNull(PerformanceImportPlan.sheetDate("31-ก.พ.-69"));
        assertNull(PerformanceImportPlan.sheetDate("25 Oct"));
        assertNull(PerformanceImportPlan.scoreCell("m", ""));
        assertEquals(ScoreKind.SCORE, PerformanceImportPlan.scoreCell("m", "0").kind());
        assertNotEquals(ScoreKind.SCORE, PerformanceImportPlan.scoreCell("m", "12.5").kind());
    }

    /** ทดสอบกรณี aDonationColumnTheMappingDoesNotNameStopsTheImport */
    @Test
    void aDonationColumnTheMappingDoesNotNameStopsTheImport() {
        HashMap<String,String> partial = new HashMap<>(COLUMNS); partial.remove("บริจาค รอบ 4 (สะสม)");
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER, DONATIONS, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), partial));
        assertTrue(plan.issues.contains(new PerformanceImportPlan.Issue("error", "DONATION_COLUMN_NOT_MAPPED", "บริจาค รอบ 4 (สะสม)")), plan.issues.toString());
        HashMap<String,String> placeholder = new HashMap<>(COLUMNS); placeholder.put("บริจาค รอบ 4 (สะสม)", "<กรอกวันที่>");
        PerformanceImportPlan unfilled = PerformanceImportPlan.parse(MASTER, DONATIONS, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), placeholder));
        assertTrue(unfilled.issues.stream().anyMatch(issue -> issue.code().equals("INVALID_DONATION_DATE")));
    }

    /** ทดสอบกรณี donationSheetStopsAtTheSummaryBlockBelowTheMemberTable */
    @Test
    void donationSheetStopsAtTheSummaryBlockBelowTheMemberTable() {
        // The real sheet keeps a status summary and analysis tables under the members; their rows must never be read as members.
        String withSummary = DONATIONS + "\n,,,,,,\n,,,,,,\nสรุปภาพรวมสถานะ,,,,,,\n,,ปกติ,16,,,\n,,Fixture Alpha,2240,150,70,9999";
        PerformanceImportPlan plan = PerformanceImportPlan.parse(MASTER, withSummary, new PerformanceImportPlan.Mapping(members("alpha-id", "beta-id"), COLUMNS));
        assertTrue(plan.issues.isEmpty(), plan.issues.toString());
        assertEquals(new DonationRecord(6650, "2026-10-25"), plan.donations.get("alpha-id").getLast());
    }
}
