package com.burapa.guildseedfinder.performance.Model;

/** What one history entry did to a member's result in a round. */
public enum ScoreChangeAction {
    /** Not recorded before, now has a score, no score or absent. */
    RECORD,
    /** A number changed to another number. */
    SCORE_CHANGE,
    /** The kind changed (for example SCORE to NO_SCORE, or ABSENT to SCORE). */
    STATUS_CHANGE,
    /** Cleared back to "not recorded". */
    CLEAR
}
