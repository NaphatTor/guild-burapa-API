package com.burapa.guildseedfinder.performance.Model;

import java.util.List;

/**
 * {@code rounds} lists every round, newest last. {@code members} carries scores only for {@code scoreRounds}, the window
 * the caller asked for (the newest six by default); full history per member comes from the member scores endpoint.
 */
public record PerformanceOverview(int passThreshold, List<CompetitionRound> rounds, List<Integer> scoreRounds,
                                  List<MemberPerformance> members) {}
