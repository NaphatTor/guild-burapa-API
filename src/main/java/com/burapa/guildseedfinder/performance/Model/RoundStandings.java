package com.burapa.guildseedfinder.performance.Model;

import java.util.List;

/**
 * League table of one round for every active member, computed in one place so the league page, the copied summary and
 * the member page all rank the same way. {@code previousRoundNo} is the round just before in round order (null for the
 * first round). {@code complete} means every active member has an entry (score, no score or absent) for the round.
 * {@code entries} lists ranked members first (rank, then name), then everyone without a rank.
 */
public record RoundStandings(int roundNo, String date, Integer previousRoundNo, String previousDate,
                             boolean complete, boolean previousComplete, int passThreshold,
                             int activeMembers, int recorded, int notRecorded, int passed, int noScore, int absent,
                             List<StandingEntry> entries) {}
