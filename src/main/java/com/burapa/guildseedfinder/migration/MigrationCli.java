package com.burapa.guildseedfinder.migration;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.Strictness;
import java.io.StringReader;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** Separate CLI entry point: never starts Spring or contacts production. */
public final class MigrationCli {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    /** จุดเริ่มต้นของ CLI รัน run แล้วจบโปรแกรมด้วย exit code ที่ได้ */
    public static void main(String[] args) { System.exit(run(args)); }
    /** ตรวจ argument สร้างแผน (inspect/apply กับ Emulator ถ้าสั่ง) เขียนรายงาน คืน exit code */
    static int run(String[] args) {
        try {
            var inputs = new ArrayList<Path>(); Path mappingsFile = null, report = null; boolean apply = false, emulator = false;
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
            var mappings = new LinkedHashMap<String, String>();
            if (mappingsFile != null) {
                var object = read(mappingsFile);
                if (!object.keySet().equals(Set.of("members")) || !object.get("members").isJsonObject()) throw new IllegalArgumentException("INVALID_MAPPINGS");
                for (var entry : object.getAsJsonObject("members").entrySet()) {
                    if (!entry.getValue().isJsonPrimitive() || !entry.getValue().getAsJsonPrimitive().isString() || !MigrationPlan.validId(entry.getValue().getAsString())) throw new IllegalArgumentException("INVALID_MAPPINGS");
                    mappings.put(entry.getKey(), entry.getValue().getAsString());
                }
            }
            var documents = new ArrayList<JsonObject>(); for (Path input : inputs) documents.add(read(input));
            var plan = MigrationPlan.parse(documents, mappings);
            MigrationStore.Result changes = null;
            if (emulator && plan.errors() == 0) {
                try (var db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
                    var store = new MigrationStore(db);
                    changes = store.inspect(plan);
                    if (apply && plan.errors() == 0) changes = store.apply(plan);
                }
            }
            var counts = new LinkedHashMap<String, Object>();
            counts.put("members", plan.members.size()); counts.put("flowers", plan.flowers.size()); counts.put("seeds", plan.seedCount());
            counts.put("invalidIssues", plan.errors()); counts.put("warnings", plan.warnings()); counts.put("duplicates", plan.duplicates);
            var result = new LinkedHashMap<String, Object>(); result.put("schemaVersion", 1); result.put("generatedAt", Instant.now().toString());
            result.put("mode", apply ? "emulator-apply" : emulator ? "emulator-dry-run" : "offline-dry-run");
            result.put("counts", counts); result.put("changes", changes); result.put("issues", plan.issues);
            result.put("memberMapping", plan.members.values());
            Files.createDirectories(report.getParent()); Files.writeString(report, JSON.toJson(result), StandardOpenOption.CREATE_NEW);
            System.out.println(JSON.toJson(Map.of("mode", result.get("mode"), "counts", counts, "changes", changes == null ? "not-read-offline" : changes)));
            return plan.errors() == 0 ? 0 : 2;
        } catch (IllegalArgumentException exception) {
            System.err.println("Migration refused: check arguments/schema/private report path or loopback Emulator 8083. No input contents are printed."); return 2;
        } catch (Exception exception) {
            System.err.println("Migration failed (details withheld). Check the local Emulator and source format. A partial apply is additive; inspect and rerun. No production fallback."); return 3;
        }
    }
    /** อ่านไฟล์เป็น JSON แบบ strict ต้องเป็น object เดียวและไม่เกิน 10,000,000 ไบต์ */
    private static JsonObject read(Path path) throws Exception {
        if (Files.size(path) > 10_000_000) throw new IllegalArgumentException("INPUT_TOO_LARGE");
        var reader = new JsonReader(new StringReader(Files.readString(path))); reader.setStrictness(Strictness.STRICT);
        var value = JsonParser.parseReader(reader);
        if (!value.isJsonObject() || reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) throw new IllegalArgumentException("EXPECTED_OBJECT");
        return value.getAsJsonObject();
    }
}
