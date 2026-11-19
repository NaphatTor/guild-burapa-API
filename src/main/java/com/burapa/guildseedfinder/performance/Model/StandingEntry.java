package com.burapa.guildseedfinder.performance.Model;

/**
 * One active member in {@link RoundStandings}. {@code kind} null means "not recorded yet" for that round.
 * {@code rank} is set only for a numeric score (0 included); equal scores share a rank (1, 1, 3).
 * {@code rankChange} (positive = moved up) and {@code scoreChange} are set only when both rounds are fully recorded
 * and the member has a number in both.
 */
public record StandingEntry(String memberId, String gameName, String nickname, ScoreKind kind, Integer score, Integer rank,
                            ScoreKind previousKind, Integer previousScore, Integer previousRank,
                            Integer rankChange, Integer scoreChange) {}
