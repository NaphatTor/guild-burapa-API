package com.burapa.guildseedfinder.migration;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.Strictness;
import java.io.StringReader;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import com.google.cloud.firestore.Firestore;

/** Separate CLI entry point: never starts Spring or contacts production. */
public final class MigrationCli {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    /**
     * จุดเริ่มต้นของ CLI รัน run แล้วจบโปรแกรมด้วย exit code ที่ได้
     *
     * @param args อาร์กิวเมนต์ที่ส่งมาตอนเริ่มโปรแกรม
     */
    public static void main(String[] args) { System.exit(run(args)); }
    /**
     * ตรวจ argument สร้างแผน (inspect/apply กับ Emulator ถ้าสั่ง) เขียนรายงาน คืน exit code
     *
     * @param args อาร์กิวเมนต์ที่ส่งมาตอนเริ่มโปรแกรม
     * @return จำนวนเต็ม
     */
    static int run(String[] args) {
        try {
            ArrayList<Path> inputs = new ArrayList<Path>(); Path mappingsFile = null, report = null; boolean apply = false, emulator = false;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--input" -> inputs.add(Path.of(args[++i]));
                    case "--mappings" -> mappingsFile = Path.of(args[++i]);
                    case "--report" -> report = Path.of(args[++i]);
                    case "--apply" -> { apply = true; emulator = true; }
                    case "--emulator" -> emulator = true;
                    default -> throw new IllegalArgumentException("UNKNOWN_ARGUMENT");
                }
            }
            if (inputs.isEmpty()) throw new IllegalArgumentException("INPUT_REQUIRED");
            if (report == null) report = Path.of("migration-private", "report-" + System.currentTimeMillis() + ".json");
            report = report.toAbsolutePath().normalize();
            boolean privatePath = false; for (Path part : report) if (part.toString().equals("migration-private")) privatePath = true;
            if (!privatePath || Files.exists(report)) throw new IllegalArgumentException("NEW_PRIVATE_REPORT_PATH_REQUIRED");
            for (Path input : inputs) if (input.toAbsolutePath().normalize().equals(report)) throw new IllegalArgumentException("REPORT_MUST_NOT_OVERWRITE_SOURCE");
            LinkedHashMap<String,String> mappings = new LinkedHashMap<String, String>();
            if (mappingsFile != null) {
                JsonObject object = read(mappingsFile);
                if (!object.keySet().equals(Set.of("members")) || !object.get("members").isJsonObject()) throw new IllegalArgumentException("INVALID_MAPPINGS");
                for (Map.Entry<String,JsonElement> entry : object.getAsJsonObject("members").entrySet()) {
                    if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString() || !MigrationPlan.validId(entry.getValue().getAsString())) throw new IllegalArgumentException("INVALID_MAPPINGS");
                    mappings.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
            ArrayList<JsonObject> documents = new ArrayList<JsonObject>(); for (Path input : inputs) documents.add(read(input));
            MigrationPlan plan = MigrationPlan.parse(documents, mappings);
            MigrationStore.Result changes = null;
            if (emulator && plan.errors() == 0) {
                try (Firestore db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
                    MigrationStore store = new MigrationStore(db);
                    changes = store.inspect(plan);
                    if (apply && plan.errors() == 0) changes = store.apply(plan);
                }
            }
            LinkedHashMap<String,Object> counts = new LinkedHashMap<String, Object>();
            counts.put("members", plan.members.size()); counts.put("flowers", plan.flowers.size()); counts.put("seeds", plan.seedCount());
            counts.put("invalidIssues", plan.errors()); counts.put("warnings", plan.warnings()); counts.put("duplicates", plan.duplicates);
            LinkedHashMap<String,Object> result = new LinkedHashMap<String, Object>(); result.put("schemaVersion", 1); result.put("generatedAt", Instant.now().toString());
            result.put("mode", apply ? "emulator-apply" : emulator ? "emulator-dry-run" : "offline-dry-run");
            result.put("counts", counts); result.put("changes", changes); result.put("issues", plan.issues);
            result.put("memberMapping", plan.members.values());
            Files.createDirectories(report.getParent()); Files.writeString(report, JSON.toJson(result), StandardOpenOption.CREATE_NEW);
            System.out.println(JSON.toJson(Map.of("mode", result.get("mode"), "counts", counts, "changes", changes == null ? "not-read-offline" : changes)));
            return plan.errors() == 0 ? 0 : 2;
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException exception) {
            System.err.println("Migration refused: check arguments/schema/private report path or loopback Emulator 8083. No input contents are printed."); return 2;
        } catch (Exception exception) {
            System.err.println("Migration failed (details withheld). Check the local Emulator and source format. A partial apply is additive; inspect and rerun. No production fallback."); return 3;
        }
    }
    /**
     * อ่านไฟล์เป็น JSON แบบ strict ต้องเป็น object เดียวและไม่เกิน 10,000,000 ไบต์
     *
     * @param path ค่า path ชนิด Path ที่เมธอดรับมา
     * @return ค่าชนิด JsonObject
     */
    private static JsonObject read(Path path) throws Exception {
        if (Files.size(path) > 10_000_000) throw new IllegalArgumentException("INPUT_TOO_LARGE");
        JsonElement value = StrictMigrationJsonParser.parse(Files.readString(path));
        if (!value.isJsonObject()) throw new IllegalArgumentException("EXPECTED_OBJECT");
        return value.getAsJsonObject();
    }
}
