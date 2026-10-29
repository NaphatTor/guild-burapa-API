package com.burapa.guildseedfinder.performance;

/** A stored result together with its member, as read from Firestore. */
public record ScoreEntry(String memberId, int roundNo, ScoreKind kind, Integer score) {
    /** แปลงเป็น RoundScore (ตัด memberId ออก) */
    RoundScore toRoundScore() { return new RoundScore(roundNo, kind, score); }
}
