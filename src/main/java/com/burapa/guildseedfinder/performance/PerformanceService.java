package com.burapa.guildseedfinder.performance;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.burapa.guildseedfinder.member.MemberService;
import com.burapa.guildseedfinder.member.MemberSummary;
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

    public PerformanceService(PerformanceDao performance, MemberService members) {
        this.performance = performance;
        this.members = members;
    }

    /**
     * Active members only: anyone who left is left out of the list, while their stored history stays untouched.
     * Scores are returned for the newest {@code recentRounds} rounds.
     */
    public PerformanceOverview overview(Integer recentRounds) {
        int window = PerformanceRequests.recentRounds(recentRounds);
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

    public RoundsInfo roundsInfo() { return new RoundsInfo(performance.threshold(), performance.rounds()); }

    /** Every recorded round for one active member, oldest first. */
    public List<RoundScore> memberScores(String memberIdPath) {
        String memberId = activeMember(memberIdPath);
        return sorted(performance.scoresForMember(memberId).stream().map(ScoreEntry::toRoundScore).toList());
    }

    public DonationHistory donationHistory(String memberIdPath) {
        return performance.donationHistory(activeMember(memberIdPath));
    }

    public CompetitionRound createRound(UserProfile actor, Map<String, Object> body) {
        requireAdmin(actor);
        return performance.createRound(PerformanceRequests.roundCreate(body), actor.uid());
    }

    public CompetitionRound updateRound(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        requireAdmin(actor);
        int roundNo = PerformanceRequests.roundNo(roundNoPath);
        return performance.updateRoundDate(roundNo, PerformanceRequests.roundPatch(body), actor.uid());
    }

    public void saveScores(UserProfile actor, String roundNoPath, Map<String, Object> body) {
        requireAdmin(actor);
        int roundNo = PerformanceRequests.roundNo(roundNoPath);
        performance.saveScores(roundNo, PerformanceRequests.scores(body), actor.uid());
    }

    public DonationRecord addDonation(UserProfile actor, String memberIdPath, Map<String, Object> body) {
        requireAdmin(actor);
        String memberId = PerformanceRequests.memberId(memberIdPath);
        return performance.addDonation(memberId, PerformanceRequests.donation(body), actor.uid());
    }

    public int saveThreshold(UserProfile actor, Map<String, Object> body) {
        requireAdmin(actor);
        return performance.saveThreshold(PerformanceRequests.threshold(body), actor.uid());
    }

    private String activeMember(String memberIdPath) {
        String memberId = PerformanceRequests.memberId(memberIdPath);
        if (!performance.memberIsActive(memberId)) throw new ResourceNotFoundException();
        return memberId;
    }

    private static List<RoundScore> sorted(List<RoundScore> scores) {
        return scores.stream().sorted(Comparator.comparingInt(RoundScore::roundNo)).toList();
    }

    static void requireAdmin(UserProfile actor) {
        if (actor == null || !actor.active() || actor.role() != UserRole.ADMIN)
            throw new AccessDeniedException("Administrator access is required.");
    }
}
