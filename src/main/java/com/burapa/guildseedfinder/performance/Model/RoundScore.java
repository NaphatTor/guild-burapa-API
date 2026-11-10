package com.burapa.guildseedfinder.performance.Model;

/** A stored result. {@code score} is set only when {@code kind} is SCORE. */
public record RoundScore(int roundNo, ScoreKind kind, Integer score) {}
