package com.burapa.guildseedfinder.performance.Model;

import java.util.List;

/** Results for one active member. Rounds missing from {@code scores} are not recorded yet. */
public record MemberPerformance(String memberId, String gameName, String nickname, List<RoundScore> scores,
                                DonationRecord donation) {}
