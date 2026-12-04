package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationHistory;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;
import com.google.cloud.Timestamp;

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
import java.util.UUID;
import com.google.cloud.firestore.QueryDocumentSnapshot;

/**
 * Firestore layout (all new collections; members and seeds are only read, never written):
 * <ul>
 *   <li>{@code settings/performance}: passThreshold</li>
 *   <li>{@code competitionRounds/{roundNo}}: roundNo, date</li>
 *   <li>{@code competitionScores/{roundNo}_{memberId}}: roundNo, memberId, kind, score (absent document = not recorded)</li>
 *   <li>{@code competitionScoreHistory/{autoId}}: one entry per real score change (roundNo, memberId, before/after,
 *       actor, changedAt), written in the score transaction</li>
 *   <li>{@code donationTotals/{memberId}}: latest total and recordedOn; {@code .../updates/{autoId}}: every update</li>
 * </ul>
 */
@Repository
public class GuildLeaguePerformanceFirestoreDao {
    static final String SETTINGS = "settings";
    static final String SETTINGS_DOC = "performance";
    static final String ROUNDS = "competitionRounds";
    static final String SCORES = "competitionScores";
    static final String DONATIONS = "donationTotals";
    static final String DONATION_UPDATES = "updates";
    static final String HISTORY = "competitionScoreHistory";
    private static final int READ_SECONDS = 5;
    private static final int WRITE_SECONDS = 15;
    private static final int IN_QUERY_LIMIT = 30;

    private final Firestore firestore;

    /**
     * รับ Firestore มาใช้งาน (dependency injection)
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public GuildLeaguePerformanceFirestoreDao(Firestore firestore) { this.firestore = firestore; }

    // ---------- reads ----------

    /**
     * อ่านคะแนนเกณฑ์ผ่านจาก settings ถ้ายังไม่มีเอกสารใช้ค่าเริ่มต้น
     *
     * @return จำนวนเต็ม
     */
    public int threshold() {
        DocumentSnapshot document = LeagueFirestoreOperations.await(settings().get(), READ_SECONDS);
        if (!document.exists()) return LeaguePerformanceRequestValidator.DEFAULT_THRESHOLD;
        return wholeNumber(document.get("passThreshold"), 0, LeaguePerformanceRequestValidator.MAX_SCORE);
    }

    /**
     * อ่านรอบทั้งหมดแล้วเรียงตามเลขรอบจากน้อยไปมาก
     *
     * @return รายการข้อมูลรอบการแข่งขัน
     */
    public List<CompetitionRound> rounds() {
        List<QueryDocumentSnapshot> documents = LeagueFirestoreOperations.await(firestore.collection(ROUNDS).get(), READ_SECONDS).getDocuments();
        return documents.stream().map(GuildLeaguePerformanceFirestoreDao::round)
                .sorted(Comparator.comparingInt(CompetitionRound::roundNo)).toList();
    }

    /**
     * อ่านคะแนนของรอบที่ระบุ แบ่งอ่านทีละไม่เกิน 30 รอบตามข้อจำกัดของ Firestore
     *
     * @param roundNos ค่า roundNos ชนิด {@code List<Integer>} ที่เมธอดรับมา
     * @return รายการค่าชนิด ScoreEntry
     */
    public List<ScoreEntry> scoresForRounds(List<Integer> roundNos) {
        ArrayList<ScoreEntry> result = new ArrayList<ScoreEntry>();
        // Firestore "in" accepts at most 30 values, so long windows are read in chunks.
        for (int start = 0; start < roundNos.size(); start += IN_QUERY_LIMIT) {
            List<Integer> chunk = roundNos.subList(start, Math.min(roundNos.size(), start + IN_QUERY_LIMIT));
            Query query = firestore.collection(SCORES).whereIn("roundNo", new ArrayList<Object>(chunk));
            LeagueFirestoreOperations.await(query.get(), READ_SECONDS).getDocuments().forEach(document -> result.add(score(document)));
        }
        return result;
    }

    /**
     * อ่านคะแนนทุกรอบของสมาชิกหนึ่งคน
     *
     * @param memberId รหัสสมาชิก
     * @return รายการค่าชนิด ScoreEntry
     */
    public List<ScoreEntry> scoresForMember(String memberId) {
        List<QueryDocumentSnapshot> documents = LeagueFirestoreOperations.await(firestore.collection(SCORES).whereEqualTo("memberId", memberId).get(),
                READ_SECONDS).getDocuments();
        return documents.stream().map(GuildLeaguePerformanceFirestoreDao::score).toList();
    }

    /**
     * อ่านยอดบริจาคล่าสุดของทุกคน คืนเป็น Map ตาม memberId
     *
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, DonationRecord>}
     */
    public Map<String, DonationRecord> latestDonations() {
        List<QueryDocumentSnapshot> documents = LeagueFirestoreOperations.await(firestore.collection(DONATIONS).get(), READ_SECONDS).getDocuments();
        HashMap<String,DonationRecord> result = new HashMap<String, DonationRecord>();
        documents.forEach(document -> result.put(document.getId(), donation(document)));
        return result;
    }

    /**
     * อ่านยอดล่าสุดและประวัติการอัปเดตของสมาชิก เรียงใหม่ไปเก่า
     *
     * @param memberId รหัสสมาชิก
     * @return ประวัติยอดบริจาค
     */
    public DonationHistory donationHistory(String memberId) {
        DocumentSnapshot latestDocument = LeagueFirestoreOperations.await(firestore.collection(DONATIONS).document(memberId).get(), READ_SECONDS);
        DonationRecord latest = latestDocument.exists() ? donation(latestDocument) : null;
        List<DonationRecord> updates = LeagueFirestoreOperations.await(firestore.collection(DONATIONS).document(memberId)
                        .collection(DONATION_UPDATES).get(), READ_SECONDS).getDocuments()
                .stream().map(GuildLeaguePerformanceFirestoreDao::donation)
                .sorted(Comparator.comparing(DonationRecord::recordedOn).reversed()).toList();
        return new DonationHistory(memberId, latest, updates);
    }

    /**
     * True when {@code members/{memberId}} exists and is active. Used to hide members who have left.
     *
     * @param memberId รหัสสมาชิก
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public boolean memberIsActive(String memberId) {
        DocumentSnapshot document = LeagueFirestoreOperations.await(member(memberId).get(), READ_SECONDS);
        return document.exists() && Boolean.TRUE.equals(document.get("active"));
    }

    // ---------- writes (ADMIN only, enforced by the service) ----------

    /**
     * สร้างเอกสารรอบใหม่ใน transaction ถ้ามีเลขรอบนี้อยู่แล้วโยน ConflictException
     *
     * @param round ข้อมูลรอบการแข่งขัน ที่ส่งเข้าเมธอด
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลรอบการแข่งขัน
     */
    public CompetitionRound createRound(CompetitionRound round, String actorUid) {
        DocumentReference reference = firestore.collection(ROUNDS).document(Integer.toString(round.roundNo()));
        return LeagueFirestoreOperations.await(firestore.runTransaction(transaction -> {
            if (transaction.get(reference).get().exists()) throw new ConflictException();
            HashMap<String,Object> values = new HashMap<String, Object>();
            values.put("roundNo", round.roundNo());
            values.put("date", round.date());
            values.put("createdAt", FieldValue.serverTimestamp());
            values.put("updatedAt", FieldValue.serverTimestamp());
            values.put("updatedBy", actorUid);
            transaction.create(reference, values);
            return round;
        }), WRITE_SECONDS);
    }

    /**
     * แก้วันที่ของรอบใน transaction ถ้าไม่มีรอบนี้โยน ResourceNotFoundException
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @param date ค่า date ชนิด String ที่เมธอดรับมา
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลรอบการแข่งขัน
     */
    public CompetitionRound updateRoundDate(int roundNo, String date, String actorUid) {
        DocumentReference reference = firestore.collection(ROUNDS).document(Integer.toString(roundNo));
        return LeagueFirestoreOperations.await(firestore.runTransaction(transaction -> {
            if (!transaction.get(reference).get().exists()) throw new ResourceNotFoundException();
            transaction.update(reference, Map.of("date", date, "updatedAt", FieldValue.serverTimestamp(), "updatedBy", actorUid));
            return new CompetitionRound(roundNo, date);
        }), WRITE_SECONDS);
    }

    /**
     * เหมือน saveScores แบบมีชื่อผู้แก้ ใช้ uid เป็นชื่อ (สำหรับ importer ที่ไม่มีบัญชีผู้ใช้)
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @param entries ค่า entries ชนิด {@code List<LeaguePerformanceRequestValidator.ScoreWrite>} ที่เมธอดรับมา
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     */
    public void saveScores(int roundNo, List<LeaguePerformanceRequestValidator.ScoreWrite> entries, String actorUid) {
        saveScores(roundNo, entries, actorUid, actorUid);
    }

    /**
     * All entries commit together or none do. Every member must exist and be active; the round must exist.
     * Each real change also writes one {@code competitionScoreHistory} document in the same transaction, so a score and its
     * history entry are never stored apart. An entry equal to what is stored (or clearing an unrecorded member) writes
     * nothing at all, neither the score nor history.
     * @param roundNo เลขรอบการแข่งขัน
     * @param entries ค่า entries ชนิด {@code List<LeaguePerformanceRequestValidator.ScoreWrite>} ที่เมธอดรับมา
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @param actorName ค่า actorName ชนิด String ที่เมธอดรับมา
     */
    public void saveScores(int roundNo, List<LeaguePerformanceRequestValidator.ScoreWrite> entries, String actorUid, String actorName) {
        DocumentReference roundReference = firestore.collection(ROUNDS).document(Integer.toString(roundNo));
        LeagueFirestoreOperations.await(firestore.runTransaction(transaction -> {
            if (!transaction.get(roundReference).get().exists()) throw new ResourceNotFoundException();
            DocumentReference[] members = entries.stream().map(entry -> member(entry.memberId())).toArray(DocumentReference[]::new);
            HashMap<String, String> names = new HashMap<String, String>();
            for (DocumentSnapshot member : transaction.getAll(members).get()) {
                if (!member.exists()) throw new ResourceNotFoundException();
                if (!Boolean.TRUE.equals(member.get("active"))) throw new InvalidRequestException();
                names.put(member.getId(), member.get("gameName") instanceof String name ? name : member.getId());
            }
            DocumentReference[] scoreReferences = entries.stream().map(entry -> scoreReference(roundNo, entry.memberId()))
                    .toArray(DocumentReference[]::new);
            HashMap<String, DocumentSnapshot> stored = new HashMap<String, DocumentSnapshot>();
            for (DocumentSnapshot document : transaction.getAll(scoreReferences).get()) stored.put(document.getId(), document);
            int sequence = 0;
            for (LeaguePerformanceRequestValidator.ScoreWrite entry : entries) {
                DocumentReference reference = scoreReference(roundNo, entry.memberId());
                DocumentSnapshot existing = stored.get(reference.getId());
                ScoreValue before = existing != null && existing.exists() ? storedValue(existing) : null;
                ScoreValue after = LeagueScoreChangeClassifier.after(entry);
                ScoreChangeAction action = LeagueScoreChangeClassifier.action(before, after);
                if (action == null) continue; // same value again: no score write, no history entry
                if (entry.kind() == null) transaction.delete(reference);
                else {
                    HashMap<String,Object> values = new HashMap<String, Object>();
                    values.put("roundNo", roundNo);
                    values.put("memberId", entry.memberId());
                    values.put("kind", entry.kind().name());
                    values.put("score", entry.score());
                    values.put("updatedAt", FieldValue.serverTimestamp());
                    values.put("updatedBy", actorUid);
                    transaction.set(reference, values);
                }
                HashMap<String,Object> history = new HashMap<String, Object>();
                history.put("roundNo", roundNo);
                history.put("memberId", entry.memberId());
                history.put("memberName", names.getOrDefault(entry.memberId(), entry.memberId()));
                history.put("actorUid", actorUid);
                history.put("actorName", actorName == null || actorName.isBlank() ? actorUid : actorName);
                history.put("action", action.name());
                history.put("beforeKind", before == null || before.kind() == null ? null : before.kind().name());
                history.put("beforeScore", before == null ? null : before.score());
                history.put("afterKind", after == null ? null : after.kind().name());
                history.put("afterScore", after == null ? null : after.score());
                history.put("changedAt", FieldValue.serverTimestamp());
                history.put("sequence", sequence++);
                transaction.create(firestore.collection(HISTORY).document(), history);
            }
            return null;
        }), WRITE_SECONDS);
    }

    /**
     * ประวัติการแก้คะแนนของรอบนั้น ใหม่สุดก่อน (เรียงในหน่วยความจำ เพื่อไม่ต้องใช้ composite index)
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @return รายการรายการแก้คะแนน
     */
    public List<ScoreHistoryEntry> scoreHistory(int roundNo) {
        List<QueryDocumentSnapshot> documents = LeagueFirestoreOperations.await(
                firestore.collection(HISTORY).whereEqualTo("roundNo", roundNo).get(), READ_SECONDS).getDocuments();
        record Sortable(ScoreHistoryEntry entry, Timestamp at, long sequence) {}
        return documents.stream().map(document -> new Sortable(history(document), document.getTimestamp("changedAt"),
                        document.get("sequence") instanceof Number number ? number.longValue() : 0L))
                .sorted(Comparator.comparing(Sortable::at, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(Comparator.comparingLong(Sortable::sequence).reversed())
                        .thenComparing(item -> item.entry().id()))
                .map(Sortable::entry).toList();
    }

    /**
     * Stores one cumulative snapshot in the history and moves "latest" only when the snapshot is not older.
     *
     * @param memberId รหัสสมาชิก
     * @param incoming ข้อมูลยอดบริจาคที่บันทึก ที่ส่งเข้าเมธอด
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    public DonationRecord addDonation(String memberId, DonationRecord incoming, String actorUid) {
        return storeDonation(memberId, incoming, actorUid, false);
    }

    /**
     * Import path: one deterministic history document per date ({@code import-yyyy-MM-dd}), so rerunning an import
     * rewrites the same snapshot instead of adding a second one. Latest still follows {@link LatestMemberDonation}.
     * @param memberId รหัสสมาชิก
     * @param incoming ข้อมูลยอดบริจาคที่บันทึก ที่ส่งเข้าเมธอด
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    public DonationRecord importDonation(String memberId, DonationRecord incoming, String actorUid) {
        return storeDonation(memberId, incoming, actorUid, true);
    }

    /**
     * The two entry points differ only in how the history document is named (random for a manual entry, per date for an import).
     *
     * @param memberId รหัสสมาชิก
     * @param incoming ข้อมูลยอดบริจาคที่บันทึก ที่ส่งเข้าเมธอด
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @param importing ค่า importing ชนิด boolean ที่เมธอดรับมา
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    private DonationRecord storeDonation(String memberId, DonationRecord incoming, String actorUid, boolean importing) {
        DocumentReference latestReference = firestore.collection(DONATIONS).document(memberId);
        DocumentReference memberReference = member(memberId);
        DocumentReference updateReference = latestReference.collection(DONATION_UPDATES)
                .document(importing ? "import-" + incoming.recordedOn() : UUID.randomUUID().toString());
        return LeagueFirestoreOperations.await(firestore.runTransaction(transaction -> {
            DocumentSnapshot member = transaction.get(memberReference).get();
            if (!member.exists()) throw new ResourceNotFoundException();
            if (!Boolean.TRUE.equals(member.get("active"))) throw new InvalidRequestException();
            DocumentSnapshot latestDocument = transaction.get(latestReference).get();
            DonationRecord current = latestDocument.exists() ? donation(latestDocument) : null;
            DonationRecord chosen = LatestMemberDonation.choose(current, incoming);
            HashMap<String,Object> update = new HashMap<String, Object>();
            update.put("total", incoming.total());
            update.put("recordedOn", incoming.recordedOn());
            update.put("createdAt", FieldValue.serverTimestamp());
            update.put("createdBy", actorUid);
            if (importing) transaction.set(updateReference, update); else transaction.create(updateReference, update);
            if (chosen == incoming) {
                HashMap<String,Object> latest = new HashMap<String, Object>();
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
     * Reads one round, or null when it does not exist.
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @return ข้อมูลรอบการแข่งขัน
     */
    public CompetitionRound round(int roundNo) {
        DocumentSnapshot document = LeagueFirestoreOperations.await(firestore.collection(ROUNDS).document(Integer.toString(roundNo)).get(), READ_SECONDS);
        return document.exists() ? round(document) : null;
    }

    /**
     * บันทึกคะแนนเกณฑ์ผ่านลง settings แล้วคืนค่าที่บันทึก
     *
     * @param value ค่า value ชนิด int ที่เมธอดรับมา
     * @param actorUid ค่า actorUid ชนิด String ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    public int saveThreshold(int value, String actorUid) {
        LeagueFirestoreOperations.await(settings().set(Map.of("passThreshold", value, "updatedAt", FieldValue.serverTimestamp(),
                "updatedBy", actorUid)), WRITE_SECONDS);
        return value;
    }

    // ---------- mapping ----------

    /**
     * คืนอ้างอิงเอกสาร settings/performance
     *
     * @return ตำแหน่งเอกสารใน Firestore
     */
    private DocumentReference settings() { return firestore.collection(SETTINGS).document(SETTINGS_DOC); }
    /**
     * คืนอ้างอิงเอกสารคะแนน {roundNo}_{memberId}
     *
     * @param roundNo เลขรอบการแข่งขัน
     * @param memberId รหัสสมาชิก
     * @return ตำแหน่งเอกสารใน Firestore
     */
    private DocumentReference scoreReference(int roundNo, String memberId) {
        return firestore.collection(SCORES).document(roundNo + "_" + memberId);
    }
    /**
     * คืนอ้างอิงเอกสารสมาชิกตาม memberId
     *
     * @param memberId รหัสสมาชิก
     * @return ตำแหน่งเอกสารใน Firestore
     */
    private DocumentReference member(String memberId) { return firestore.collection("members").document(memberId); }

    /**
     * แปลงเอกสาร Firestore เป็น CompetitionRound ถ้าข้อมูลผิดรูปแบบโยน DATA_UNAVAILABLE
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return ข้อมูลรอบการแข่งขัน
     */
    static CompetitionRound round(DocumentSnapshot document) {
        int roundNo = wholeNumber(document.get("roundNo"), 1, LeaguePerformanceRequestValidator.MAX_ROUND_NO);
        if (!document.getId().equals(Integer.toString(roundNo)) || !(document.get("date") instanceof String date))
            throw new DataUnavailableException();
        return new CompetitionRound(roundNo, safeDate(date));
    }

    /**
     * แปลงเอกสาร Firestore เป็น ScoreEntry ตรวจ kind กับ score ให้สอดคล้อง ผิดโยน DATA_UNAVAILABLE
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return ค่าชนิด ScoreEntry
     */
    static ScoreEntry score(DocumentSnapshot document) {
        int roundNo = wholeNumber(document.get("roundNo"), 1, LeaguePerformanceRequestValidator.MAX_ROUND_NO);
        if (!(document.get("memberId") instanceof String memberId) || !(document.get("kind") instanceof String kindText))
            throw new DataUnavailableException();
        ScoreKind kind;
        try { kind = ScoreKind.valueOf(kindText); }
        catch (IllegalArgumentException exception) { throw new DataUnavailableException(); }
        Object rawScore = document.get("score");
        Integer score = null;
        if (kind == ScoreKind.SCORE) score = wholeNumber(rawScore, 0, LeaguePerformanceRequestValidator.MAX_SCORE);
        else if (rawScore != null) throw new DataUnavailableException();
        return new ScoreEntry(memberId, roundNo, kind, score);
    }

    /**
     * ค่าที่เก็บอยู่ก่อนแก้ ถ้าเอกสารเดิมอ่านไม่ได้ (ข้อมูลเก่าเสีย) ยังให้แก้ทับได้ และบันทึกค่าก่อนเป็น kind ว่าง (ไม่ทราบ)
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return ค่าชนิด ScoreValue
     */
    private static ScoreValue storedValue(DocumentSnapshot document) {
        try {
            ScoreEntry entry = score(document);
            return new ScoreValue(entry.kind(), entry.score());
        } catch (DataUnavailableException exception) {
            return new ScoreValue(null, null);
        }
    }

    /**
     * แปลงเอกสารประวัติเป็น ScoreHistoryEntry ถ้าข้อมูลผิดรูปแบบโยน DATA_UNAVAILABLE
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return รายการแก้คะแนน
     */
    static ScoreHistoryEntry history(DocumentSnapshot document) {
        int roundNo = wholeNumber(document.get("roundNo"), 1, LeaguePerformanceRequestValidator.MAX_ROUND_NO);
        if (!(document.get("memberId") instanceof String memberId) || !(document.get("actorUid") instanceof String actorUid)
                || !(document.get("action") instanceof String actionText))
            throw new DataUnavailableException();
        ScoreChangeAction action;
        try { action = ScoreChangeAction.valueOf(actionText); }
        catch (IllegalArgumentException exception) { throw new DataUnavailableException(); }
        String memberName = document.get("memberName") instanceof String name ? name : memberId;
        String actorName = document.get("actorName") instanceof String name ? name : actorUid;
        Timestamp changedAt = document.getTimestamp("changedAt");
        return new ScoreHistoryEntry(document.getId(), roundNo, memberId, memberName, actorUid, actorName,
                changedAt == null ? null : changedAt.toDate().toInstant().toString(), action,
                historyValue(document.get("beforeKind"), document.get("beforeScore"), action != ScoreChangeAction.RECORD),
                historyValue(document.get("afterKind"), document.get("afterScore"), action != ScoreChangeAction.CLEAR));
    }

    /**
     * ค่าก่อน/หลังในประวัติ: present=false คือ "ยังไม่บันทึก" (null), kind อ่านไม่ได้ = ไม่ทราบ
     *
     * @param kindValue ค่า kindValue ชนิด Object ที่เมธอดรับมา
     * @param scoreValue ค่า scoreValue ชนิด Object ที่เมธอดรับมา
     * @param present ค่า present ชนิด boolean ที่เมธอดรับมา
     * @return ค่าชนิด ScoreValue
     */
    private static ScoreValue historyValue(Object kindValue, Object scoreValue, boolean present) {
        if (!present) return null;
        ScoreKind kind = null;
        if (kindValue instanceof String text) {
            try { kind = ScoreKind.valueOf(text); }
            catch (IllegalArgumentException exception) { throw new DataUnavailableException(); }
        }
        Integer score = kind == ScoreKind.SCORE ? wholeNumber(scoreValue, 0, LeaguePerformanceRequestValidator.MAX_SCORE) : null;
        return new ScoreValue(kind, score);
    }

    /**
     * แปลงเอกสาร Firestore เป็น DonationRecord ถ้าข้อมูลผิดรูปแบบโยน DATA_UNAVAILABLE
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    static DonationRecord donation(DocumentSnapshot document) {
        Object total = document.get("total");
        if (!(total instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.longValue() < 0 || number.longValue() > LeaguePerformanceRequestValidator.MAX_DONATION
                || !(document.get("recordedOn") instanceof String recordedOn))
            throw new DataUnavailableException();
        return new DonationRecord(number.longValue(), safeDate(recordedOn));
    }

    /**
     * ตรวจวันที่ ถ้าไม่ถูกต้องให้โยน DATA_UNAVAILABLE (ข้อมูลที่เก็บไว้เสีย)
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String safeDate(String value) {
        try { return LeaguePerformanceRequestValidator.date(value); }
        catch (InvalidRequestException exception) { throw new DataUnavailableException(); }
    }

    /**
     * แปลงค่าที่อ่านจาก Firestore เป็น int ในช่วง min ถึง max ถ้าไม่ผ่านโยน DATA_UNAVAILABLE
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @param min ค่า min ชนิด int ที่เมธอดรับมา
     * @param max ค่า max ชนิด int ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    private static int wholeNumber(Object value, int min, int max) {
        if (!(value instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())
                || number.longValue() < min || number.longValue() > max)
            throw new DataUnavailableException();
        return number.intValue();
    }
}
