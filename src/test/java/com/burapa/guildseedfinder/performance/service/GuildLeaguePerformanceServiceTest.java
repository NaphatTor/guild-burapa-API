package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.MemberPerformance;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.RoundStandings;
import com.burapa.guildseedfinder.performance.Model.StandingEntry;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
import java.time.Duration;

class GuildLeaguePerformanceServiceTest {
    static final UserProfile ADMIN = new UserProfile("admin", "admin1", UserRole.ADMIN, null, true);
    static final UserProfile MEMBER = new UserProfile("member", "member1", UserRole.MEMBER, "m-1", true);
    private GuildLeaguePerformanceFirestoreDao dao;
    private MemberService members;
    private GuildLeaguePerformanceService service;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach void setup() {
        dao = mock(GuildLeaguePerformanceFirestoreDao.class);
        members = mock(MemberService.class);
        service = new GuildLeaguePerformanceService(dao, members);
        when(dao.threshold()).thenReturn(230);
        when(dao.latestDonations()).thenReturn(Map.of());
    }

    /** ทดสอบกรณี overviewUsesNewestSixRoundsOfAnyLengthAndKeepsDepartedMembersOut */
    @Test
    void overviewUsesNewestSixRoundsOfAnyLengthAndKeepsDepartedMembersOut() {
        // Eight rounds: nothing caps the count, and the default window is the newest six (3 to 8).
        when(dao.rounds()).thenReturn(IntStream.rangeClosed(1, 8).mapToObj(n -> new CompetitionRound(n, "2026-11-0" + Math.min(n, 9))).toList());
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "Player A", "A", true, 3)));
        when(dao.scoresForRounds(List.of(3, 4, 5, 6, 7, 8))).thenReturn(List.of(
                new ScoreEntry("m-1", 6, ScoreKind.SCORE, 1021),
                new ScoreEntry("m-1", 4, ScoreKind.NO_SCORE, null),
                new ScoreEntry("left-1", 6, ScoreKind.SCORE, 88)));
        when(dao.latestDonations()).thenReturn(Map.of("m-1", new DonationRecord(6980, "2026-10-25"),
                "left-1", new DonationRecord(10, "2026-10-04")));

        PerformanceOverview overview = service.overview(null);

        assertEquals(230, overview.passThreshold());
        assertEquals(8, overview.rounds().size());
        assertEquals(List.of(3, 4, 5, 6, 7, 8), overview.scoreRounds());
        assertEquals(1, overview.members().size());
        MemberPerformance member = overview.members().getFirst();
        assertEquals(List.of(new RoundScore(4, ScoreKind.NO_SCORE, null), new RoundScore(6, ScoreKind.SCORE, 1021)), member.scores());
        assertEquals(new DonationRecord(6980, "2026-10-25"), member.donation());
    }

    /** ทดสอบกรณี overviewWithNoRoundsSkipsTheScoreQuery */
    @Test
    void overviewWithNoRoundsSkipsTheScoreQuery() {
        when(dao.rounds()).thenReturn(List.of());
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "A", null, true, 0)));
        PerformanceOverview overview = service.overview(6);
        assertTrue(overview.scoreRounds().isEmpty());
        assertTrue(overview.members().getFirst().scores().isEmpty());
        assertNull(overview.members().getFirst().donation());
        verify(dao, never()).scoresForRounds(any());
    }

    /** ทดสอบกรณี memberHistoryIsOnlyForActiveMembers */
    @Test
    void memberHistoryIsOnlyForActiveMembers() {
        when(dao.memberIsActive("m-1")).thenReturn(true);
        when(dao.scoresForMember("m-1")).thenReturn(List.of(new ScoreEntry("m-1", 7, ScoreKind.SCORE, 0),
                new ScoreEntry("m-1", 1, ScoreKind.ABSENT, null)));
        assertEquals(List.of(new RoundScore(1, ScoreKind.ABSENT, null), new RoundScore(7, ScoreKind.SCORE, 0)), service.memberScores("m-1"));
        when(dao.memberIsActive("left-1")).thenReturn(false);
        assertThrows(ResourceNotFoundException.class, () -> service.memberScores("left-1"));
        assertThrows(ResourceNotFoundException.class, () -> service.donationHistory("left-1"));
    }

    /** ทดสอบกรณี writesRequireAnActiveAdminAndNeverReachTheDaoOtherwise */
    @Test
    void writesRequireAnActiveAdminAndNeverReachTheDaoOtherwise() {
        UserProfile inactiveAdmin = new UserProfile("old", "old", UserRole.ADMIN, null, false);
        for (UserProfile actor : new UserProfile[]{null, MEMBER, inactiveAdmin}) {
            assertThrows(AccessDeniedException.class, () -> service.createRound(actor, Map.of("roundNo", 7, "date", "2026-11-01")));
            assertThrows(AccessDeniedException.class, () -> service.saveScores(actor, "7", Map.of()));
            assertThrows(AccessDeniedException.class, () -> service.addDonation(actor, "m-1", Map.of()));
            assertThrows(AccessDeniedException.class, () -> service.saveThreshold(actor, Map.of("passThreshold", 1)));
            assertThrows(AccessDeniedException.class, () -> service.updateRound(actor, "7", Map.of("date", "2026-11-01")));
        }
        verify(dao, never()).createRound(any(), any());
        verify(dao, never()).saveScores(anyInt(), any(), any(), any());
        verify(dao, never()).addDonation(any(), any(), any());
        verify(dao, never()).saveThreshold(anyInt(), any());
    }

    /** ทดสอบกรณี adminWritesPassParsedValuesAndActor */
    @Test
    void adminWritesPassParsedValuesAndActor() {
        when(dao.createRound(any(), any())).thenAnswer(call -> call.getArgument(0));
        assertEquals(new CompetitionRound(8, "2026-11-08"), service.createRound(ADMIN, Map.of("roundNo", 8, "date", "2026-11-08")));
        verify(dao).createRound(new CompetitionRound(8, "2026-11-08"), "admin");
        service.saveScores(ADMIN, "7", Map.of("entries", List.of(Map.of("memberId", "m-1", "kind", "SCORE", "score", 0))));
        verify(dao).saveScores(7, List.of(new LeaguePerformanceRequestValidator.ScoreWrite("m-1", ScoreKind.SCORE, 0)), "admin", "admin1");
        service.addDonation(ADMIN, "m-1", Map.of("total", 6980, "recordedOn", "2026-10-25"));
        verify(dao).addDonation("m-1", new DonationRecord(6980, "2026-10-25"), "admin");
    }

    /** ทดสอบกรณี cachedReadsReloadOnlyAfterAnAdminWrite */
    @Test
    void cachedReadsReloadOnlyAfterAnAdminWrite() {
        GuildLeaguePerformanceService cached = new GuildLeaguePerformanceService(dao, members,
                new ApiReadCaches(Duration.ofMinutes(5)));
        when(dao.rounds()).thenReturn(List.of(new CompetitionRound(1, "2026-11-01")));
        when(members.listActive()).thenReturn(List.of());
        when(dao.saveThreshold(anyInt(), any())).thenReturn(250);

        cached.overview(null); cached.overview(null);
        cached.roundsInfo(); cached.roundsInfo();
        verify(dao, times(2)).rounds(); // one load for the default window, one for roundsInfo
        cached.overview(3);
        verify(dao, times(3)).rounds(); // another window is cached on its own

        cached.saveThreshold(ADMIN, Map.of("passThreshold", 250));
        cached.overview(null); cached.roundsInfo();
        verify(dao, times(5)).rounds();
    }

    /** ทดสอบกรณี aDepartedMemberIsNotCachedAsFound */
    @Test
    void aDepartedMemberIsNotCachedAsFound() {
        GuildLeaguePerformanceService cached = new GuildLeaguePerformanceService(dao, members,
                new ApiReadCaches(Duration.ofMinutes(5)));
        when(dao.memberIsActive("m-1")).thenReturn(false, true);
        assertThrows(ResourceNotFoundException.class, () -> cached.memberScores("m-1"));
        when(dao.scoresForMember("m-1")).thenReturn(List.of());
        assertEquals(List.of(), cached.memberScores("m-1"));
        assertEquals(List.of(), cached.memberScores("m-1"));
        verify(dao, times(2)).memberIsActive("m-1");
    }
    /** ทดสอบกรณี standingsDefaultToTheNewestRoundWithAnyActiveEntryAndCompareWithTheRoundBefore */
    @Test
    void standingsDefaultToTheNewestRoundWithAnyActiveEntryAndCompareWithTheRoundBefore() {
        when(dao.rounds()).thenReturn(List.of(new CompetitionRound(6, "2026-10-25"), new CompetitionRound(7, "2026-11-01"),
                new CompetitionRound(8, "2026-11-08")));
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "A", null, true, 0), new MemberSummary("m-2", "B", null, true, 0)));
        when(dao.scoresForRounds(List.of(8))).thenReturn(List.of(new ScoreEntry("left-1", 8, ScoreKind.SCORE, 5))); // only a departed member
        when(dao.scoresForRounds(List.of(7))).thenReturn(List.of(new ScoreEntry("m-1", 7, ScoreKind.SCORE, 300),
                new ScoreEntry("m-2", 7, ScoreKind.SCORE, 300)));
        when(dao.scoresForRounds(List.of(6))).thenReturn(List.of(new ScoreEntry("m-1", 6, ScoreKind.SCORE, 100),
                new ScoreEntry("m-2", 6, ScoreKind.SCORE, 200)));
        RoundStandings standings = service.standings(null);
        assertEquals(7, standings.roundNo());
        assertEquals(6, standings.previousRoundNo());
        assertEquals(List.of(1, 1), standings.entries().stream().map(StandingEntry::rank).toList());
        assertEquals(1, standings.entries().stream().filter(item -> item.memberId().equals("m-1")).findFirst().orElseThrow().rankChange());
    }

    /** ทดสอบกรณี explicitStandingsReadBothRoundsInOneQueryAndMissingRoundsAre404 */
    @Test
    void explicitStandingsReadBothRoundsInOneQueryAndMissingRoundsAre404() {
        when(dao.rounds()).thenReturn(List.of(new CompetitionRound(3, "2026-10-04"), new CompetitionRound(5, "2026-10-18")));
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "A", null, true, 0)));
        when(dao.scoresForRounds(List.of(3, 5))).thenReturn(List.of(new ScoreEntry("m-1", 5, ScoreKind.SCORE, 0)));
        RoundStandings standings = service.standings(5);
        assertEquals(3, standings.previousRoundNo(), "previous means the round before in order, not roundNo - 1");
        assertEquals(1, standings.entries().getFirst().rank());
        assertFalse(standings.previousComplete());
        assertThrows(ResourceNotFoundException.class, () -> service.standings(4));
        assertThrows(com.burapa.guildseedfinder.common.error.InvalidRequestException.class, () -> service.standings(0));
        when(dao.rounds()).thenReturn(List.of());
        assertThrows(ResourceNotFoundException.class, () -> service.standings(null));
    }

    /** ทดสอบกรณี standingsWithNothingRecordedUseTheNewestRound */
    @Test
    void standingsWithNothingRecordedUseTheNewestRound() {
        when(dao.rounds()).thenReturn(List.of(new CompetitionRound(1, "2026-11-01"), new CompetitionRound(2, "2026-11-08")));
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "A", null, true, 0)));
        when(dao.scoresForRounds(any())).thenReturn(List.of());
        RoundStandings standings = service.standings(null);
        assertEquals(2, standings.roundNo());
        assertEquals(0, standings.recorded());
        assertEquals(1, standings.notRecorded());
    }

    /** ทดสอบกรณี historyIsAdminOnlyEvenWhenCalledDirectly */
    @Test
    void historyIsAdminOnlyEvenWhenCalledDirectly() {
        UserProfile inactiveAdmin = new UserProfile("old", "old", UserRole.ADMIN, null, false);
        for (UserProfile actor : new UserProfile[]{null, MEMBER, inactiveAdmin})
            assertThrows(AccessDeniedException.class, () -> service.scoreHistory(actor, "7"));
        verify(dao, never()).scoreHistory(anyInt());
        when(dao.scoreHistory(7)).thenReturn(List.of());
        assertEquals(List.of(), service.scoreHistory(ADMIN, "7"));
        assertThrows(com.burapa.guildseedfinder.common.error.InvalidRequestException.class, () -> service.scoreHistory(ADMIN, "07"));
    }
}
