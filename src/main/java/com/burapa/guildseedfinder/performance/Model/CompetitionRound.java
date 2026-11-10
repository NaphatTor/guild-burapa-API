package com.burapa.guildseedfinder.performance.Model;

/** One race round. {@code date} is an ISO local date (yyyy-MM-dd). Rounds are open ended; nothing caps their count. */
public record CompetitionRound(int roundNo, String date) {}
