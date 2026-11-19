package com.burapa.guildseedfinder.performance.Model;

/**
 * One change to one member's result, written in the same transaction as the score. {@code changedAt} is an ISO-8601
 * instant (server time). {@code memberName} and {@code actorName} are the names at the time of the change.
 */
public record ScoreHistoryEntry(String id, int roundNo, String memberId, String memberName, String actorUid, String actorName,
                                String changedAt, ScoreChangeAction action, ScoreValue before, ScoreValue after) {}
