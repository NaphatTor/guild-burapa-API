package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Comparator;

/** Real Firestore DAO behavior against the fixed local Emulator only. Synthetic fixtures, no production access. */
@EnabledIfEnvironmentVariable(named = "RUN_PERFORMANCE_EMULATOR_TEST", matches = "true")
class GuildLeaguePerformanceEmulatorTest {
    static Firestore db;
    static GuildLeaguePerformanceFirestoreDao dao;

    @BeforeAll static void connect() {
        if (!"127.0.0.1:8083".equals(System.getenv("FIRESTORE_EMULATOR_HOST"))
                || (System.getenv("GOOGLE_APPLICATION_CREDENTIALS") != null && !System.getenv("GOOGLE_APPLICATION_CREDENTIALS").isBlank()))
            throw new IllegalStateException("Performance Emulator tests require loopback Firestore 8083 and no credential");
        db = FirestoreOptions.newBuilder().setProjectId("burapa-ed6dd").setEmulatorHost("127.0.0.1:8083").build().getService();
        dao = new GuildLeaguePerformanceFirestoreDao(db);
    }
    @AfterAll static void close() throws Exception { if (db != null) db.close(); }

    /**
     * ส่งผลจาก member กลับให้ส่วนที่เรียกใช้
     *
     * @param active สถานะเปิดใช้งาน
     * @return ข้อความ
     */
    static String member(boolean active) throws Exception {
        String id = "performance-" + UUID.randomUUID();
        db.collection("members").document(id).create(Map.of("gameName", "Synthetic performance fixture", "active", active,
                "seedVersion", 0L)).get();
        return id;
    }
    /**
     * เรียก ThreadLocalRandom.current แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return จำนวนเต็ม
     */
    static int freshRound() { return ThreadLocalRandom.current().nextInt(50_000, 99_999); }

    /** ทดสอบกรณี roundsAreUniqueAndScoresKeepTheirFourStates */
    @Test
    void roundsAreUniqueAndScoresKeepTheirFourStates() throws Exception {
        int round = freshRound();
        dao.createRound(new CompetitionRound(round, "2026-11-01"), "fixture-admin");
        assertThrows(ConflictException.class, () -> dao.createRound(new CompetitionRound(round, "2026-11-08"), "fixture-admin"));
        String zero = member(true), noScore = member(true), absent = member(true), notRecorded = member(true);
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(zero, ScoreKind.SCORE, 0),
                new LeaguePerformanceRequestValidator.ScoreWrite(noScore, ScoreKind.NO_SCORE, null),
                new LeaguePerformanceRequestValidator.ScoreWrite(absent, ScoreKind.ABSENT, null)), "fixture-admin");
        List<ScoreEntry> stored = dao.scoresForRounds(List.of(round));
        assertTrue(stored.contains(new ScoreEntry(zero, round, ScoreKind.SCORE, 0)));
        assertTrue(stored.contains(new ScoreEntry(noScore, round, ScoreKind.NO_SCORE, null)));
        assertTrue(stored.contains(new ScoreEntry(absent, round, ScoreKind.ABSENT, null)));
        assertTrue(stored.stream().noneMatch(entry -> entry.memberId().equals(notRecorded)));
        // Clearing returns a member to "not recorded".
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(absent, null, null)), "fixture-admin");
        assertTrue(dao.scoresForMember(absent).isEmpty());
    }

    /** ทดสอบกรณี scoreBatchIsAllOrNothing */
    @Test
    void scoreBatchIsAllOrNothing() throws Exception {
        int round = freshRound();
        dao.createRound(new CompetitionRound(round, "2026-11-01"), "fixture-admin");
        String active = member(true), left = member(false);
        assertThrows(InvalidRequestException.class, () -> dao.saveScores(round, List.of(
                new LeaguePerformanceRequestValidator.ScoreWrite(active, ScoreKind.SCORE, 500),
                new LeaguePerformanceRequestValidator.ScoreWrite(left, ScoreKind.SCORE, 500)), "fixture-admin"));
        assertTrue(dao.scoresForMember(active).isEmpty());
        assertThrows(ResourceNotFoundException.class, () -> dao.saveScores(100_000, // never created by these fixtures (they use 50000-99998)
                List.of(new LeaguePerformanceRequestValidator.ScoreWrite(active, ScoreKind.ABSENT, null)), "fixture-admin"));
    }

    /** ทดสอบกรณี donationHistoryKeepsEverySnapshotAndLatestIsNeverASum */
    @Test
    void donationHistoryKeepsEverySnapshotAndLatestIsNeverASum() throws Exception {
        String id = member(true);
        dao.addDonation(id, new DonationRecord(3330, "2026-10-04"), "fixture-admin");
        dao.addDonation(id, new DonationRecord(6980, "2026-10-25"), "fixture-admin");
        DonationRecord afterLateEntry = dao.addDonation(id, new DonationRecord(4710, "2026-10-11"), "fixture-admin");
        assertEquals(new DonationRecord(6980, "2026-10-25"), afterLateEntry);
        DonationHistory history = dao.donationHistory(id);
        assertEquals(new DonationRecord(6980, "2026-10-25"), history.latest());
        assertEquals(List.of("2026-10-25", "2026-10-11", "2026-10-04"), history.updates().stream().map(DonationRecord::recordedOn).toList());
        assertEquals(new DonationRecord(6980, "2026-10-25"), dao.latestDonations().get(id));
        assertThrows(InvalidRequestException.class, () -> dao.addDonation(member(false), new DonationRecord(1, "2026-10-25"), "fixture-admin"));
    }

    /** ทดสอบกรณี importApplyIsRepeatableAndSkipsDepartedMembers */
    @Test
    void importApplyIsRepeatableAndSkipsDepartedMembers() throws Exception {
        String alpha = member(true), beta = member(true);
        int base = freshRound();
        String master = String.join("\n",
                ",,,,20-ก.ย.-69,27-ก.ย.-69,",
                "x,x,ชื่อสมาชิกปัจจุบัน,สถานะ,คะแนน รอบ " + base + ",คะแนน รอบ " + (base + 1) + ",บริจาครอบ X (สะสม)",
                "1,1,Import Alpha,ปกติ,0,ไม่มีคะแนน,100",
                "2,2,Import Beta,สมาชิกใหม่,-,250,",
                "3,,Import Gone,ออก/พ้นสภาพ,5,5,");
        PerformanceImportPlan.Mapping mapping = new PerformanceImportPlan.Mapping(Map.of("Import Alpha", alpha, "Import Beta", beta),
                Map.of("บริจาครอบ X (สะสม)", "2026-10-25"));
        PerformanceImportPlan plan = PerformanceImportPlan.parse(master, null, mapping);
        assertEquals(0, plan.errors(), plan.issues.toString());
        PerformanceImportCli.inspect(plan, dao);
        assertEquals(0, plan.errors(), plan.issues.toString());
        Map<String,Object> first = PerformanceImportCli.apply(plan, dao);
        assertEquals(2, first.get("roundsCreated"));
        PerformanceImportPlan again = PerformanceImportPlan.parse(master, null, mapping);
        PerformanceImportCli.inspect(again, dao);
        assertEquals(0, again.errors(), "rerun sees the same dates");
        Map<String,Object> second = PerformanceImportCli.apply(again, dao);
        assertEquals(0, second.get("roundsCreated"));
        assertEquals(List.of(new RoundScore(base, ScoreKind.SCORE, 0), new RoundScore(base + 1, ScoreKind.NO_SCORE, null)),
                dao.scoresForMember(alpha).stream().map(ScoreEntry::toRoundScore).sorted(Comparator.comparingInt(RoundScore::roundNo)).toList());
        DonationHistory history = dao.donationHistory(alpha);
        assertEquals(1, history.updates().size(), "rerun rewrote the dated snapshot instead of adding one");
        assertEquals(new DonationRecord(100, "2026-10-25"), history.latest());
        assertEquals(List.of("Import Gone"), again.skippedDeparted);
    }
    /** ทดสอบกรณี historyIsWrittenWithTheScoreAndRepeatsAreSkipped */
    @Test
    void historyIsWrittenWithTheScoreAndRepeatsAreSkipped() throws Exception {
        int round = freshRound();
        dao.createRound(new CompetitionRound(round, "2026-11-01"), "fixture-admin");
        String a = member(true), b = member(true), c = member(true);
        // Several members at once (the paste path) record one entry each.
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(a, ScoreKind.SCORE, 0),
                new LeaguePerformanceRequestValidator.ScoreWrite(b, ScoreKind.SCORE, 700),
                new LeaguePerformanceRequestValidator.ScoreWrite(c, null, null)), "fixture-admin", "Fixture Admin");
        List<ScoreHistoryEntry> first = dao.scoreHistory(round);
        assertEquals(2, first.size(), "clearing a never-recorded member is not a change");
        assertTrue(first.stream().allMatch(entry -> entry.action() == ScoreChangeAction.RECORD && entry.before() == null));
        assertTrue(first.stream().allMatch(entry -> "Fixture Admin".equals(entry.actorName()) && entry.changedAt() != null));
        assertEquals("Synthetic performance fixture", first.getFirst().memberName());

        // Saving the same values again writes no history.
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(a, ScoreKind.SCORE, 0),
                new LeaguePerformanceRequestValidator.ScoreWrite(b, ScoreKind.SCORE, 700)), "fixture-admin", "Fixture Admin");
        assertEquals(2, dao.scoreHistory(round).size());

        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(a, ScoreKind.SCORE, 450)), "fixture-admin", "Fixture Admin");
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(a, ScoreKind.NO_SCORE, null),
                new LeaguePerformanceRequestValidator.ScoreWrite(b, null, null)), "fixture-admin", "Fixture Admin");
        List<ScoreHistoryEntry> history = dao.scoreHistory(round);
        assertEquals(5, history.size());
        // Newest first: the last batch (status change + clear) comes before the score change.
        assertEquals(List.of(ScoreChangeAction.CLEAR, ScoreChangeAction.STATUS_CHANGE, ScoreChangeAction.SCORE_CHANGE),
                history.subList(0, 3).stream().map(ScoreHistoryEntry::action).toList());
        ScoreHistoryEntry cleared = history.getFirst();
        assertEquals(b, cleared.memberId());
        assertEquals(new ScoreValue(ScoreKind.SCORE, 700), cleared.before());
        assertNull(cleared.after());
        ScoreHistoryEntry changed = history.get(2);
        assertEquals(new ScoreValue(ScoreKind.SCORE, 0), changed.before());
        assertEquals(new ScoreValue(ScoreKind.SCORE, 450), changed.after());
        assertTrue(dao.scoresForMember(b).isEmpty(), "the clear really deleted the score");
    }

    /** ทดสอบกรณี aRejectedBatchLeavesNeitherScoresNorHistory */
    @Test
    void aRejectedBatchLeavesNeitherScoresNorHistory() throws Exception {
        int round = freshRound();
        dao.createRound(new CompetitionRound(round, "2026-11-01"), "fixture-admin");
        String active = member(true), left = member(false);
        assertThrows(InvalidRequestException.class, () -> dao.saveScores(round, List.of(
                new LeaguePerformanceRequestValidator.ScoreWrite(active, ScoreKind.SCORE, 500),
                new LeaguePerformanceRequestValidator.ScoreWrite(left, ScoreKind.SCORE, 500)), "fixture-admin", "Fixture Admin"));
        assertTrue(dao.scoreHistory(round).isEmpty());
        assertTrue(dao.scoresForMember(active).isEmpty());
    }

    /** ทดสอบกรณี dataStoredBeforeHistoryExistedStillReadsAndEdits */
    @Test
    void dataStoredBeforeHistoryExistedStillReadsAndEdits() throws Exception {
        int round = freshRound();
        dao.createRound(new CompetitionRound(round, "2026-11-01"), "fixture-admin");
        String id = member(true);
        // A score written the old way, with no history document.
        db.collection("competitionScores").document(round + "_" + id).set(Map.of("roundNo", round, "memberId", id,
                "kind", "SCORE", "score", 321)).get();
        assertEquals(List.of(new ScoreEntry(id, round, ScoreKind.SCORE, 321)), dao.scoresForRounds(List.of(round)));
        assertTrue(dao.scoreHistory(round).isEmpty());
        dao.saveScores(round, List.of(new LeaguePerformanceRequestValidator.ScoreWrite(id, ScoreKind.SCORE, 400)), "fixture-admin", "Fixture Admin");
        List<ScoreHistoryEntry> history = dao.scoreHistory(round);
        assertEquals(1, history.size());
        assertEquals(new ScoreValue(ScoreKind.SCORE, 321), history.getFirst().before());
    }
}
