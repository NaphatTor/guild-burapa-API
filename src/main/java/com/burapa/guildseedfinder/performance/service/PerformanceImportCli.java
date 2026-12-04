package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;

import com.burapa.guildseedfinder.migration.MigrationStore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.burapa.guildseedfinder.migration.StrictMigrationJsonParser;
import com.google.cloud.firestore.Firestore;
import java.util.Comparator;
import java.util.LinkedHashSet;

/**
 * Separate CLI entry point for importing the guild sheet. It never starts Spring and never reaches production:
 * the only Firestore it opens is the loopback Emulator accepted by {@link MigrationStore#connect(String)}.
 * Modes: offline dry run (default), {@code --emulator} read-only check, {@code --apply} write to the Emulator.
 */
public final class PerformanceImportCli {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create();
    static final String ACTOR = "performance-import";
    private static final int BATCH = LeaguePerformanceRequestValidator.MAX_SCORE_ENTRIES;

    /** ซ่อน constructor เพราะเป็นคลาส CLI ไม่ให้สร้าง instance */
    private PerformanceImportCli() {}

    /**
     * เริ่มเครื่องมือนำเข้าข้อมูลผลงานจากคำสั่งที่ผู้ใช้ป้อน
     *
     * @param args อาร์กิวเมนต์ที่ส่งมาตอนเริ่มโปรแกรม
     */
    public static void main(String[] args) { System.exit(run(args)); }

    /**
     * อ่าน argument สร้างแผน import พิมพ์สรุปและเขียนรายงาน คืน exit code (0 ปกติ 2 มี error 3 พัง)
     *
     * @param args อาร์กิวเมนต์ที่ส่งมาตอนเริ่มโปรแกรม
     * @return จำนวนเต็ม
     */
    static int run(String[] args) {
        try {
            Path master = null, donations = null, mappingFile = null, report = null, payload = null;
            boolean apply = false, emulator = false;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--master" -> master = Path.of(args[++i]);
                    case "--donations" -> donations = Path.of(args[++i]);
                    case "--mapping" -> mappingFile = Path.of(args[++i]);
                    case "--report" -> report = Path.of(args[++i]);
                    case "--payload" -> payload = Path.of(args[++i]);
                    case "--emulator" -> emulator = true;
                    case "--apply" -> { apply = true; emulator = true; }
                    default -> throw new IllegalArgumentException("UNKNOWN_ARGUMENT");
                }
            }
            if (master == null || mappingFile == null) throw new IllegalArgumentException("MASTER_AND_MAPPING_REQUIRED");
            report = privateReport(report);
            PerformanceImportPlan plan = PerformanceImportPlan.parse(read(master), donations == null ? null : read(donations), mapping(readJson(mappingFile)));
            if (payload != null && plan.errors() == 0) writePayload(plan, privateReport(payload));
            Map<String, Object> changes = null;
            boolean applied = false;
            if (emulator && plan.errors() == 0) {
                try (Firestore db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
                    GuildLeaguePerformanceFirestoreDao dao = new GuildLeaguePerformanceFirestoreDao(db);
                    changes = inspect(plan, dao);
                    if (apply && plan.errors() == 0) { changes = apply(plan, dao); applied = true; }
                }
            }
            LinkedHashMap<String,Object> counts = new LinkedHashMap<String, Object>();
            counts.put("rounds", plan.rounds.size()); counts.put("scoreEntries", plan.scoreCount());
            counts.put("donationSnapshots", plan.donationCount()); counts.put("importedMembers", plan.importedNames.size());
            counts.put("skippedDeparted", plan.skippedDeparted.size()); counts.put("skippedByMapping", plan.skippedByMapping.size());
            counts.put("errors", plan.errors()); counts.put("warnings", plan.issues.size() - plan.errors());
            LinkedHashMap<String,Object> result = new LinkedHashMap<String, Object>();
            result.put("schemaVersion", 1); result.put("generatedAt", Instant.now().toString());
            result.put("mode", applied ? "emulator-apply" : apply ? "apply-skipped" : emulator ? "emulator-dry-run" : "offline-dry-run");
            result.put("counts", counts); result.put("changes", changes); result.put("sheetThreshold", plan.sheetThreshold);
            result.put("rounds", plan.rounds.values()); result.put("issues", plan.issues);
            result.put("importedNames", plan.importedNames); result.put("skippedDeparted", plan.skippedDeparted);
            result.put("skippedByMapping", plan.skippedByMapping);
            Files.createDirectories(report.getParent());
            Files.writeString(report, JSON.toJson(result), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
            // Console output carries counts only: names and values stay in the private report.
            System.out.println(JSON.toJson(Map.of("mode", result.get("mode"), "counts", counts,
                    "changes", changes == null ? "not-read-offline" : changes, "report", report.getFileName().toString())));
            return plan.errors() == 0 ? 0 : 2;
        } catch (IllegalArgumentException exception) {
            System.err.println("Performance import refused: check arguments, mapping file, private report path or loopback Emulator 8083.");
            return 2;
        } catch (Exception exception) {
            System.err.println("Performance import failed (details withheld). Check the Emulator and CSV format. Rerunning is safe: rounds are kept, scores and dated snapshots are rewritten in place.");
            return 3;
        }
    }

    /**
     * Offline hand-over file for the add-only sender ({@code scripts/performance-production-import.mjs}). It holds exactly
     * what the plan would write: only members present in the mapping, so departed members never appear. Nothing here is
     * sent anywhere by this CLI.
     * @param plan ค่า plan ชนิด PerformanceImportPlan ที่เมธอดรับมา
     * @param target ค่า target ชนิด Path ที่เมธอดรับมา
     */
    static void writePayload(PerformanceImportPlan plan, Path target) throws Exception {
        ArrayList<Map<String,Object>> rounds = new ArrayList<Map<String, Object>>();
        plan.rounds.values().forEach(round -> rounds.add(Map.of("roundNo", round.roundNo(), "date", round.date())));
        LinkedHashMap<String,Object> scores = new LinkedHashMap<String, Object>();
        plan.scores.forEach((roundNo, writes) -> {
            ArrayList<Map<String,Object>> entries = new ArrayList<Map<String, Object>>();
            for (LeaguePerformanceRequestValidator.ScoreWrite write : writes) {
                LinkedHashMap<String,Object> entry = new LinkedHashMap<String, Object>();
                entry.put("memberId", write.memberId()); entry.put("kind", write.kind().name());
                if (write.score() != null) entry.put("score", write.score());
                entries.add(entry);
            }
            scores.put(Integer.toString(roundNo), entries);
        });
        LinkedHashMap<String,Object> donationMap = new LinkedHashMap<String, Object>();
        plan.donations.forEach((memberId, records) -> donationMap.put(memberId, records.stream()
                .sorted(Comparator.comparing(DonationRecord::recordedOn))
                .map(record -> Map.of("total", record.total(), "recordedOn", record.recordedOn())).toList()));
        LinkedHashMap<String,Object> body = new LinkedHashMap<String, Object>();
        body.put("schemaVersion", 1); body.put("rounds", rounds); body.put("scores", scores); body.put("donations", donationMap);
        Files.createDirectories(target.getParent());
        Files.writeString(target, JSON.toJson(body), StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
    }

    /**
     * อ่านอย่างเดียว เทียบแผนกับ Emulator นับรอบที่ต้องสร้างและตรวจว่าสมาชิกยัง active
     *
     * @param plan ค่า plan ชนิด PerformanceImportPlan ที่เมธอดรับมา
     * @param dao ตัวช่วย GuildLeaguePerformanceFirestoreDao ที่เมธอดนี้เรียกใช้
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    static Map<String, Object> inspect(PerformanceImportPlan plan, GuildLeaguePerformanceFirestoreDao dao) {
        int roundsToCreate = 0, roundsExisting = 0;
        for (CompetitionRound round : plan.rounds.values()) {
            CompetitionRound existing = dao.round(round.roundNo());
            if (existing == null) roundsToCreate++;
            else if (!existing.date().equals(round.date())) plan.issues.add(new PerformanceImportPlan.Issue("error", "ROUND_DATE_DIFFERS", "รอบ " + round.roundNo()));
            else roundsExisting++;
        }
        LinkedHashSet<String> memberIds = new LinkedHashSet<String>();
        plan.scores.values().forEach(list -> list.forEach(write -> memberIds.add(write.memberId())));
        memberIds.addAll(plan.donations.keySet());
        int inactive = 0;
        for (String memberId : memberIds) if (!dao.memberIsActive(memberId)) {
            inactive++;
            plan.issues.add(new PerformanceImportPlan.Issue("error", "MEMBER_NOT_ACTIVE_OR_MISSING", memberId));
        }
        LinkedHashMap<String,Object> result = new LinkedHashMap<String, Object>();
        result.put("roundsToCreate", roundsToCreate); result.put("roundsAlreadyPresent", roundsExisting);
        result.put("mappedMembersChecked", memberIds.size()); result.put("mappedMembersNotActive", inactive);
        return result;
    }

    /**
     * เขียนแผนลง Emulator: สร้างรอบที่ยังไม่มี บันทึกคะแนนเป็นชุด และ import ยอดบริจาคเก่าไปใหม่
     *
     * @param plan ค่า plan ชนิด PerformanceImportPlan ที่เมธอดรับมา
     * @param dao ตัวช่วย GuildLeaguePerformanceFirestoreDao ที่เมธอดนี้เรียกใช้
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    static Map<String, Object> apply(PerformanceImportPlan plan, GuildLeaguePerformanceFirestoreDao dao) {
        int created = 0, scoreWrites = 0, snapshots = 0;
        for (CompetitionRound round : plan.rounds.values()) if (dao.round(round.roundNo()) == null) { dao.createRound(round, ACTOR); created++; }
        for (Map.Entry<Integer,List<LeaguePerformanceRequestValidator.ScoreWrite>> entry : plan.scores.entrySet()) {
            List<LeaguePerformanceRequestValidator.ScoreWrite> writes = entry.getValue();
            for (int start = 0; start < writes.size(); start += BATCH) {
                List<LeaguePerformanceRequestValidator.ScoreWrite> batch = writes.subList(start, Math.min(writes.size(), start + BATCH));
                dao.saveScores(entry.getKey(), batch, ACTOR);
                scoreWrites += batch.size();
            }
        }
        for (Map.Entry<String,List<DonationRecord>> entry : plan.donations.entrySet()) {
            // Oldest first, so "latest" ends on the newest snapshot even on the first run.
            ArrayList<DonationRecord> ordered = new ArrayList<>(entry.getValue());
            ordered.sort(Comparator.comparing(DonationRecord::recordedOn));
            for (DonationRecord record : ordered) { dao.importDonation(entry.getKey(), record, ACTOR); snapshots++; }
        }
        LinkedHashMap<String,Object> result = new LinkedHashMap<String, Object>();
        result.put("roundsCreated", created); result.put("scoreEntriesWritten", scoreWrites); result.put("donationSnapshotsWritten", snapshots);
        return result;
    }

    /**
     * แปลง JSON ไฟล์ mapping เป็น Mapping (members กับ donationColumns) ผิดรูปแบบโยน INVALID_MAPPING
     *
     * @param object ค่า object ชนิด JsonObject ที่เมธอดรับมา
     * @return ค่าชนิด PerformanceImportPlan.Mapping
     */
    static PerformanceImportPlan.Mapping mapping(JsonObject object) {
        if (!Set.of("members", "donationColumns").containsAll(object.keySet()) || !object.has("members")
                || !object.get("members").isJsonObject()) throw new IllegalArgumentException("INVALID_MAPPING");
        LinkedHashMap<String,String> members = new LinkedHashMap<String, String>();
        for (Map.Entry<String,JsonElement> entry : object.getAsJsonObject("members").entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonNull()) members.put(entry.getKey(), null);
            else if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) members.put(entry.getKey(), value.getAsString());
            else throw new IllegalArgumentException("INVALID_MAPPING");
        }
        LinkedHashMap<String,String> columns = new LinkedHashMap<String, String>();
        if (object.has("donationColumns")) {
            if (!object.get("donationColumns").isJsonObject()) throw new IllegalArgumentException("INVALID_MAPPING");
            for (Map.Entry<String,JsonElement> entry : object.getAsJsonObject("donationColumns").entrySet()) {
                if (entry.getValue().isJsonNull()) { columns.put(entry.getKey(), null); continue; }
                if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString())
                    throw new IllegalArgumentException("INVALID_MAPPING");
                columns.put(entry.getKey(), entry.getValue().getAsString());
            }
        }
        return new PerformanceImportPlan.Mapping(members, columns);
    }

    /**
     * คืน path รายงานที่ต้องเป็นไฟล์ใหม่ภายใต้โฟลเดอร์ migration-private ไม่เช่นนั้นโยน error
     *
     * @param report ค่า report ชนิด Path ที่เมธอดรับมา
     * @return ค่าชนิด Path
     */
    private static Path privateReport(Path report) {
        Path target = (report == null ? Path.of("migration-private", "performance-report-" + System.currentTimeMillis() + ".json") : report)
                .toAbsolutePath().normalize();
        boolean privatePath = false;
        for (Path part : target) if (part.toString().equals("migration-private")) privatePath = true;
        if (!privatePath || Files.exists(target)) throw new IllegalArgumentException("NEW_PRIVATE_REPORT_PATH_REQUIRED");
        return target;
    }

    /**
     * อ่านไฟล์เป็นข้อความ UTF-8 ถ้าใหญ่เกิน 5,000,000 ไบต์โยน INPUT_TOO_LARGE
     *
     * @param path ค่า path ชนิด Path ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String read(Path path) throws Exception {
        if (Files.size(path) > 5_000_000) throw new IllegalArgumentException("INPUT_TOO_LARGE");
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    /**
     * อ่านไฟล์เป็น JSON แบบ strict ต้องเป็น object เดียว ไม่เช่นนั้นโยน EXPECTED_OBJECT
     *
     * @param path ค่า path ชนิด Path ที่เมธอดรับมา
     * @return ค่าชนิด JsonObject
     */
    private static JsonObject readJson(Path path) throws Exception {
        JsonElement value = StrictMigrationJsonParser.parse(read(path));
        if (!value.isJsonObject()) throw new IllegalArgumentException("EXPECTED_OBJECT");
        return value.getAsJsonObject();
    }
}
