package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.MemberPerformance;
import com.burapa.guildseedfinder.performance.Model.PerformanceOverview;
import com.burapa.guildseedfinder.performance.Model.RoundScore;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;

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

class PerformanceServiceTest {
    static final UserProfile ADMIN = new UserProfile("admin", "admin1", UserRole.ADMIN, null, true);
    static final UserProfile MEMBER = new UserProfile("member", "member1", UserRole.MEMBER, "m-1", true);
    private PerformanceDao dao;
    private MemberService members;
    private PerformanceService service;

    @BeforeEach void setup() {
        dao = mock(PerformanceDao.class);
        members = mock(MemberService.class);
        service = new PerformanceService(dao, members);
        when(dao.threshold()).thenReturn(230);
        when(dao.latestDonations()).thenReturn(Map.of());
    }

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

    @Test
    void overviewWithNoRoundsSkipsTheScoreQuery() {
        when(dao.rounds()).thenReturn(List.of());
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "A", null, true, 0)));
        com.burapa.guildseedfinder.performance.Model.PerformanceOverview overview = service.overview(6);
        assertTrue(overview.scoreRounds().isEmpty());
        assertTrue(overview.members().getFirst().scores().isEmpty());
        assertNull(overview.members().getFirst().donation());
        verify(dao, never()).scoresForRounds(any());
    }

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
        verify(dao, never()).saveScores(anyInt(), any(), any());
        verify(dao, never()).addDonation(any(), any(), any());
        verify(dao, never()).saveThreshold(anyInt(), any());
    }

    @Test
    void adminWritesPassParsedValuesAndActor() {
        when(dao.createRound(any(), any())).thenAnswer(call -> call.getArgument(0));
        assertEquals(new CompetitionRound(8, "2026-11-08"), service.createRound(ADMIN, Map.of("roundNo", 8, "date", "2026-11-08")));
        verify(dao).createRound(new CompetitionRound(8, "2026-11-08"), "admin");
        service.saveScores(ADMIN, "7", Map.of("entries", List.of(Map.of("memberId", "m-1", "kind", "SCORE", "score", 0))));
        verify(dao).saveScores(7, List.of(new PerformanceRequests.ScoreWrite("m-1", ScoreKind.SCORE, 0)), "admin");
        service.addDonation(ADMIN, "m-1", Map.of("total", 6980, "recordedOn", "2026-10-25"));
        verify(dao).addDonation("m-1", new DonationRecord(6980, "2026-10-25"), "admin");
    }

    @Test
    void cachedReadsReloadOnlyAfterAnAdminWrite() {
        com.burapa.guildseedfinder.performance.service.PerformanceService cached = new PerformanceService(dao, members,
                new com.burapa.guildseedfinder.common.cache.ReadCaches(java.time.Duration.ofMinutes(5)));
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

    @Test
    void aDepartedMemberIsNotCachedAsFound() {
        com.burapa.guildseedfinder.performance.service.PerformanceService cached = new PerformanceService(dao, members,
                new com.burapa.guildseedfinder.common.cache.ReadCaches(java.time.Duration.ofMinutes(5)));
        when(dao.memberIsActive("m-1")).thenReturn(false, true);
        assertThrows(ResourceNotFoundException.class, () -> cached.memberScores("m-1"));
        when(dao.scoresForMember("m-1")).thenReturn(List.of());
        assertEquals(List.of(), cached.memberScores("m-1"));
        assertEquals(List.of(), cached.memberScores("m-1"));
        verify(dao, times(2)).memberIsActive("m-1");
    }
}
