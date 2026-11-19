package com.burapa.guildseedfinder.performance.Model;

/** A stored result in a history entry. A null ScoreValue means "not recorded"; {@code score} is set only for SCORE. */
public record ScoreValue(ScoreKind kind, Integer score) {}
