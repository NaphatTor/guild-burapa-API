package com.burapa.guildseedfinder.performance.Model;

/**
 * How a member took part in one round. A round with no stored entry for a member is "not recorded yet",
 * which is a different state from all three values here.
 */
public enum ScoreKind {
    /** A number from the race board, including 0. */
    SCORE,
    /** In the guild that round, but not on the race board. */
    NO_SCORE,
    /** Not in the guild that round. */
    ABSENT
}
