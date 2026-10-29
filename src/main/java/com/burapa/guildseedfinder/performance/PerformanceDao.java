package com.burapa.guildseedfinder.performance;

import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.error.ResourceNotFoundException;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.FieldValue;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Firestore layout (all new collections; members and seeds are only read, never written):
 * <ul>
 *   <li>{@code settings/performance}: passThreshold</li>
 *   <li>{@code competitionRounds/{roundNo}}: roundNo, date</li>
 *   <li>{@code competitionScores/{roundNo}_{memberId}}: roundNo, memberId, kind, score (absent document = not recorded)</li>
 *   <li>{@code donationTotals/{memberId}}: latest total and recordedOn; {@code .../updates/{autoId}}: every update</li>
 * </ul>
 */
@Repository
public class PerformanceDao {
    static final String SETTINGS = "settings";
    static final String SETTINGS_DOC = "performance";
    static final String ROUNDS = "competitionRounds";
    static final String SCORES = "competitionScores";
    static final String DONATIONS = "donationTotals";
    static final String DONATION_UPDATES = "updates";
    private static final int READ_SECONDS = 5;
    private static final int WRITE_SECONDS = 15;
    private static final int IN_QUERY_LIMIT = 30;

    private final Firestore firestore;

    public PerformanceDao(Firestore firestore) { this.firestore = firestore; }

    // ---------- reads ----------

    public int threshold() {
        var document = PerformanceFirestore.await(settings().get(), READ_SECONDS);
        if (!document.exists()) return PerformanceRequests.DEFAULT_THRESHOLD;
        return wholeNumber(document.get("passThreshold"), 0, PerformanceRequests.MAX_SCORE);
    }

    public List<CompetitionRound> rounds() {
        var documents = PerformanceFirestore.await(firestore.collection(ROUNDS).get(), READ_SECONDS).getDocuments();
        return documents.stream().map(PerformanceDao::round)
                .sorted(Comparator.comparingInt(CompetitionRound::roundNo)).toList();
    }

    public List<ScoreEntry> scoresForRounds(List<Integer> roundNos) {
        var result = new ArrayList<ScoreEntry>();
        // Firestore "in" accepts at most 30 values, so long windows are read in chunks.
        for (int start = 0; start < roundNos.size(); start += IN_QUERY_LIMIT) {
            List<Integer> chunk = roundNos.subList(start, Math.min(roundNos.size(), start + IN_QUERY_LIMIT));
            Query query = firestore.collection(SCORES).whereIn("roundNo", new ArrayList<Object>(chunk));
            PerformanceFirestore.await(query.get(), READ_SECONDS).getDocuments().forEach(document -> result.add(score(document)));
        }
        return result;
    }

    public List<ScoreEntry> scoresForMember(String memberId) {
        var documents = PerformanceFirestore.await(firestore.collection(SCORES).whereEqualTo("memberId", memberId).get(),
                READ_SECONDS).getDocuments();
        return documents.stream().map(PerformanceDao::score).toList();
    }

    public Map<String, DonationRecord> latestDonations() {
        var documents = PerformanceFirestore.await(firestore.collection(DONATIONS).get(), READ_SECONDS).getDocuments();
        var result = new HashMap<String, DonationRecord>();
        documents.forEach(document -> result.put(document.getId(), donation(document)));
        return result;
    }

    public DonationHistory donationHistory(String memberId) {
        var latestDocument = PerformanceFirestore.await(firestore.collection(DONATIONS).document(memberId).get(), READ_SECONDS);
        DonationRecord latest = latestDocument.exists() ? donation(latestDocument) : null;
        var updates = PerformanceFirestore.await(firestore.collection(DONATIONS).document(memberId)
                        .collection(DONATION_UPDATES).get(), READ_SECONDS).getDocuments()
                .stream().map(PerformanceDao::donation)
                .sorted(Comparator.comparing(DonationRecord::recordedOn).reversed()).toList();
        return new DonationHistory(memberId, latest, updates);
    }

    /** True when {@code members/{memberId}} exists and is active. Used to hide members who have left. */
    public boolean memberIsActive(String memberId) {
        var document = PerformanceFirestore.await(member(memberId).get(), READ_SECONDS);
        return document.exists() && Boolean.TRUE.equals(document.get("active"));
    }

    // ---------- writes (ADMIN only, enforced by the service) ----------

    public CompetitionRound createRound(CompetitionRound round, String actorUid) {
        DocumentReference reference = firestore.collection(ROUNDS).document(Integer.toString(round.roundNo()));
        return PerformanceFirestore.await(firestore.runTransaction(transaction -> {
            if (transaction.get(reference).get().exists()) throw new ConflictException();
            var values = new HashMap<String, Object>();
            values.put("roundNo", round.roundNo());
            values.put("date", round.date());
            values.put("createdAt", FieldValue.serverTimestamp());
            values.put("updatedAt", FieldValue.serverTimestamp());
            values.put("updatedBy", actorUid);
            transaction.create(reference, values);
            return round;
        }), WRITE_SECONDS);
    }

    public CompetitionRound updateRoundDate(int roundNo, String date, String actorUid) {
        DocumentReference reference = firestore.collection(ROUNDS).document(Integer.toString(roundNo));
        return PerformanceFirestore.await(firestore.runTransaction(transaction -> {
            if (!transaction.get(reference).get().exists()) throw new ResourceNotFoundException();
            transaction.update(reference, Map.of("date", date, "updatedAt", FieldValue.serverTimestamp(), "updatedBy", actorUid));
            return new CompetitionRound(roundNo, date);
        }), WRITE_SECONDS);
    }

    /** All entries commit together or none do. Every member must exist and be active; the round must exist. */
    public void saveScores(int roundNo, List<PerformanceRequests.ScoreWrite> entries, String actorUid) {
        DocumentReference roundReference = firestore.collection(ROUNDS).document(Integer.toString(roundNo));
        PerformanceFirestore.await(firestore.runTransaction(transaction -> {
            if (!transaction.get(roundReference).get().exists()) throw new ResourceNotFoundException();
            DocumentReference[] members = entries.stream().map(entry -> member(entry.memberId())).toArray(DocumentReference[]::new);
            for (DocumentSnapshot member : transaction.getAll(members).get()) {
                if (!member.exists()) throw new ResourceNotFoundException();
                if (!Boolean.TRUE.equals(member.get("active"))) throw new InvalidRequestException();
            }
            for (var entry : entries) {
                DocumentReference reference = firestore.collection(SCORES).document(roundNo + "_" + entry.memberId());
                if (entry.kind() == null) { transaction.delete(reference); continue; }
                var values = new HashMap<String, Object>();
                values.put("roundNo", roundNo);
                values.put("memberId", entry.memberId());
                values.put("kind", entry.kind().name());
                values.put("score", entry.score());
                values.put("updatedAt", FieldValue.serverTimestamp());
                values.put("updatedBy", actorUid);
                transaction.set(reference, values);
            }
            return null;
        }), WRITE_SECONDS);
    }

    /** Stores one cumulative snapshot in the history and moves "latest" only when the snapshot is not older. */
    public DonationRecord addDonation(String memberId, DonationRecord incoming, String actorUid) {
        DocumentReference latestReference = firestore.collection(DONATIONS).document(memberId);
        DocumentReference memberReference = member(memberId);
        return PerformanceFirestore.await(firestore.runTransaction(transaction -> {
            var member = transaction.get(memberReference).get();
            if (!member.exists()) throw new ResourceNotFoundException();
            if (!Boolean.TRUE.equals(member.get("active"))) throw new InvalidRequestException();
            var latestDocument = transaction.get(latestReference).get();
            DonationRecord current = latestDocument.exists() ? donation(latestDocument) : null;
            DonationRecord chosen = DonationLatest.choose(current, incoming);
            var update = new HashMap<String, Object>();
            update.put("total", incoming.total());
            update.put("recordedOn", incoming.recordedOn());
            update.put("createdAt", FieldValue.serverTimestamp());
            update.put("createdBy", actorUid);
            transaction.create(latestReference.collection(DONATION_UPDATES).document(), update);
            if (chosen == incoming) {
                var latest = new HashMap<String, Object>();
                latest.put("total", incoming.total());
                latest.put("recordedOn", incoming.recordedOn());
                latest.put("updatedAt", FieldValue.serverTimestamp());
                latest.put("updatedBy", actorUid);
                transaction.set(latestReference, latest);
            }
            return chosen;
        }), WRITE_SECONDS);
    }

    /**
     * Import path: one deterministic history document per date ({@code import-yyyy-MM-dd}), so rerunning an import
     * rewrites the same snapshot instead of adding a second one. Latest still follows {@link DonationLatest}.
     */
    public DonationRecord importDonation(String memberId, DonationRecord incoming, String actorUid) {
        DocumentReference latestReference = firestore.collection(DONATIONS).document(memberId);
        DocumentReference memberReference = member(memberId);
        DocumentReference updateReference = latestReference.collection(DONATION_UPDATES).document("import-" + incoming.recordedOn());
        return PerformanceFirestore.await(firestore.runTransaction(transaction -> {
            var member = transaction.get(memberReference).get();
            if (!member.exists()) throw new ResourceNotFoundException();
            if (!Boolean.TRUE.equals(member.get("active"))) throw new InvalidRequestException();
            var latestDocument = transaction.get(latestReference).get();
            DonationRecord current = latestDocument.exists() ? donation(latestDocument) : null;
            DonationRecord chosen = DonationLatest.choose(current, incoming);
            var update = new HashMap<String, Object>();
            update.put("total", incoming.total());
            update.put("recordedOn", incoming.recordedOn());
            update.put("createdAt", FieldValue.serverTimestamp());
            update.put("createdBy", actorUid);
            transaction.set(updateReference, update);
            if (chosen == incoming) {
                var latest = new HashMap<String, Object>();
                latest.put("total", incoming.total());
                latest.put("recordedOn", incoming.recordedOn());
                latest.put("updatedAt", FieldValue.serverTimestamp());
                latest.put("updatedBy", actorUid);
                transaction.set(latestReference, latest);
            }
            return chosen;
        }), WRITE_SECONDS);
    }

    /** Reads one round, or null when it does not exist. */
    public CompetitionRound round(int roundNo) {
        var document = PerformanceFirestore.await(firestore.collection(ROUNDS).document(Integer.toString(roundNo)).get(), READ_SECONDS);
        return document.exists() ? round(document) : null;
    }

    public int saveThreshold(int value, String actorUid) {
        PerformanceFirestore.await(settings().set(Map.of("passThreshold", value, "updatedAt", FieldValue.serverTimestamp(),
                "updatedBy", actorUid)), WRITE_SECONDS);
        return value;
    }

    // ---------- mapping ----------

    private DocumentReference settings() { return firestore.collection(SETTINGS).document(SETTINGS_DOC); }
    private DocumentReference member(String memberId) { return firestore.collection("members").document(memberId); }

    static CompetitionRound round(DocumentSnapshot document) {
        int roundNo = wholeNumber(document.get("roundNo"), 1, PerformanceRequests.MAX_ROUND_NO);
        if (!document.getId().equals(Integer.toString(roundNo)) || !(document.get("date") instanceof String date))
            throw new DataUnavailableException();
        return new CompetitionRound(roundNo, safeDate(date));
    }

    static ScoreEntry score(DocumentSnapshot document) {
        int roundNo = wholeNumber(document.get("roundNo"), 1, PerformanceRequests.MAX_ROUND_NO);
        if (!(document.get("memberId") instanceof String memberId) || !(document.get("kind") instanceof String kindText))
            throw new DataUnavailableException();
        ScoreKind kind;
        try { kind = ScoreKind.valueOf(kindText); }
        catch (IllegalArgumentException exception) { throw new DataUnavailableException(); }
        Object rawScore = document.get("score");
        Integer score = null;
        if (kind == ScoreKind.SCORE) score = wholeNumber(rawScore, 0, PerformanceRequests.MAX_SCORE);
        else if (rawScore != null) throw new DataUnavailableException();
        return new ScoreEntry(memberId, roundNo, kind, score);
    }

    static DonationRecord donation(DocumentSnapshot document) {
        Object total = document.get("total");
        if (!(total instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.longValue() < 0 || number.longValue() > PerformanceRequests.MAX_DONATION
                || !(document.get("recordedOn") instanceof String recordedOn))
            throw new DataUnavailableException();
        return new DonationRecord(number.longValue(), safeDate(recordedOn));
    }

    private static String safeDate(String value) {
        try { return PerformanceRequests.date(value); }
        catch (InvalidRequestException exception) { throw new DataUnavailableException(); }
    }

    private static int wholeNumber(Object value, int min, int max) {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.longValue() < min || number.longValue() > max)
            throw new DataUnavailableException();
        return number.intValue();
    }
}
