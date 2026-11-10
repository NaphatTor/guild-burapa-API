package com.burapa.guildseedfinder.migration;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.cloud.firestore.*;
import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.StringReader;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Explicit, operator-only production CLI. Never starts Spring or provisions Auth users. */
public final class ProductionMigrationCli {
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    record Options(String project, String database, Path input, String sha256, Path report, Path backup, boolean apply) {}

    /** จุดเริ่มต้นของ CLI production ถ้าพังพิมพ์ข้อความทั่วไป ไม่เปิดเผยรายละเอียด แล้วจบด้วย exit code 2 */
    public static void main(String[] args) {
        try {
            execute(parse(args, System.getenv()));
        } catch (Exception exception) {
            // SDK/parser errors can contain credentials or private document values. Never print them.
            System.err.println("Production migration refused/failed. No exception contents printed. Inspect private reports; do not blindly retry a partial apply.");
            System.exit(2);
        }
    }

    /** ตรวจ argument กับ environment (ต้องระบุโปรเจกต์ ไฟล์ input hash ตรงกัน ห้ามมี Emulator) คืน Options */
    static Options parse(String[] args, Map<String, String> env) throws Exception {
        java.util.HashMap<String,String> values = new HashMap<String, String>(); boolean apply = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--apply")) { if (apply) throw new IllegalArgumentException(); apply = true; continue; }
            if (!Set.of("--project", "--database", "--input", "--sha256", "--report", "--backup").contains(args[i])
                || i + 1 >= args.length || values.putIfAbsent(args[i], args[++i]) != null) throw new IllegalArgumentException();
        }
        if (!MigrationStore.PROJECT.equals(values.get("--project")) || !"(default)".equals(values.get("--database")))
            throw new IllegalArgumentException("EXPLICIT_TARGET_REQUIRED");
        for (String key : List.of("FIRESTORE_EMULATOR_HOST", "FIREBASE_AUTH_EMULATOR_HOST"))
            if (env.get(key) != null && !env.get(key).isBlank()) throw new IllegalArgumentException("NO_EMULATOR_ENVIRONMENT");
        Path input = Path.of(Objects.requireNonNull(values.get("--input"))).toRealPath();
        String hash = Objects.requireNonNull(values.get("--sha256")).toLowerCase(Locale.ROOT);
        if (!hash.matches("[a-f0-9]{64}") || Files.size(input) > 10_000_000
            || !hash.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)))))
            throw new IllegalArgumentException("SOURCE_HASH_MISMATCH");
        Path report = privateOutput(Path.of(Objects.requireNonNull(values.get("--report"))));
        Path backup = values.containsKey("--backup") ? privateOutput(Path.of(values.get("--backup"))) : null;
        if (apply && backup == null) throw new IllegalArgumentException("BACKUP_REQUIRED");
        if (input.equals(report) || input.equals(backup) || report.equals(backup)) throw new IllegalArgumentException();
        return new Options(MigrationStore.PROJECT, "(default)", input, hash, report, backup, apply);
    }

    /** ตรวจว่า path ผลลัพธ์เป็นไฟล์ใหม่ใน migration-private และอยู่นอก Git checkout */
    static Path privateOutput(Path path) throws Exception {
        path = path.toAbsolutePath().normalize();
        if (Files.exists(path)) throw new IllegalArgumentException("NEW_OUTPUT_REQUIRED");
        boolean privateDirectory = false;
        for (Path part : path.getParent()) if (part.toString().equals("migration-private")) privateDirectory = true;
        if (!privateDirectory) throw new IllegalArgumentException("PRIVATE_DIRECTORY_REQUIRED");
        // Resolve existing ancestors to reject symlink/junction routes into any Git checkout.
        Path ancestor = path.getParent();
        while (ancestor != null && !Files.exists(ancestor)) ancestor = ancestor.getParent();
        if (ancestor == null) throw new IllegalArgumentException();
        for (Path current = ancestor.toRealPath(); current != null; current = current.getParent())
            if (Files.exists(current.resolve(".git"))) throw new IllegalArgumentException("OUTPUT_MUST_BE_OUTSIDE_GIT");
        return path;
    }

    /** อ่านไฟล์ starter เป็นแผน ต้องไม่มี error/warning/ซ้ำ และมี 13 สมาชิก 65 ดอกไม้ 79 seed พอดี */
    static MigrationPlan readStarter(Options options) throws Exception {
        // Hash the exact bytes that are parsed, so a file swapped after the first check in parse() cannot slip through.
        byte[] bytes = Files.readAllBytes(options.input());
        if (!options.sha256().equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))))
            throw new IllegalArgumentException("SOURCE_HASH_MISMATCH");
        com.google.gson.JsonElement value = StrictJson.parse(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
        if (!value.isJsonObject()) throw new IllegalArgumentException();
        // Same stable member/flower mapping as the confirmed Emulator import; no inferred remapping.
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(value.getAsJsonObject()), Map.of());
        if (plan.errors() != 0 || plan.warnings() != 0 || plan.duplicates.values().stream().anyMatch(n -> n != 0)
            || plan.members.size() != 13 || plan.flowers.size() != 65 || plan.seedCount() != 79)
            throw new IllegalArgumentException("CONFIRMED_STARTER_ONLY");
        return plan;
    }

    /** รัน production: ตรวจแผนกับ Firestore เขียนรายงาน ถ้า --apply จะสำรองข้อมูลก่อนแล้วเขียนแผน */
    private static void execute(Options options) throws Exception {
        com.burapa.guildseedfinder.migration.MigrationPlan plan = readStarter(options);
        // ADC is loaded by Google's SDK only. No credential parsing, serialization or printing here.
        GoogleCredentials credentials = GoogleCredentials.getApplicationDefault();
        if (!(credentials instanceof ServiceAccountCredentials account) || !options.project().equals(account.getProjectId()))
            throw new IllegalArgumentException("CREDENTIAL_PROJECT_MISMATCH");
        try (Firestore db = FirestoreOptions.newBuilder().setProjectId(options.project()).setDatabaseId(options.database())
                .setCredentials(credentials).build().getService()) {
            com.burapa.guildseedfinder.migration.MigrationStore store = new MigrationStore(db);
            com.burapa.guildseedfinder.migration.MigrationStore.Result changes = store.inspect(plan);
            for (com.google.cloud.firestore.QueryDocumentSnapshot document : db.collection("flowers").get().get(30, TimeUnit.SECONDS).getDocuments()) {
                Object name = document.get("normalizedName");
                if (name instanceof String normalized && plan.flowers.values().stream()
                        .anyMatch(f -> f.normalizedName().equals(normalized) && !f.flowerId().equals(document.getId())))
                    plan.error("EXISTING_NONCANONICAL_FLOWER_ID", "flowers");
            }
            java.util.List<com.google.cloud.firestore.QueryDocumentSnapshot> users = db.collection("users").get().get(30, TimeUnit.SECONDS).getDocuments();
            long admins = users.stream().filter(d -> "ADMIN".equals(d.get("role")) && Boolean.TRUE.equals(d.get("active"))).count();
            java.util.LinkedHashMap<String,Object> report = new LinkedHashMap<String, Object>();
            report.put("project", options.project()); report.put("database", options.database());
            report.put("sourceSha256", options.sha256()); report.put("generatedAt", Instant.now().toString());
            report.put("mode", options.apply() ? "production-apply-preflight" : "production-dry-run");
            report.put("members", plan.members.size()); report.put("flowers", plan.flowers.size()); report.put("seedLinks", plan.seedCount());
            report.put("existingUserProfiles", users.size()); report.put("activeAdminProfiles", admins);
            report.put("issues", plan.issues); report.put("memberMapping", plan.members.values()); report.put("changes", changes);
            writeNew(options.report(), JSON.toJsonTree(report));
            if (plan.errors() != 0 || plan.warnings() != 0) throw new IllegalArgumentException("TARGET_CONFLICT_REVIEW_REQUIRED");
            if (options.apply()) {
                // Snapshot every document/subcollection before the first write, including existing account profiles.
                com.google.gson.JsonObject snapshot = new JsonObject(); com.google.gson.JsonArray documents = new JsonArray();
                for (com.google.cloud.firestore.CollectionReference collection : db.listCollections()) snapshotCollection(collection, documents);
                snapshot.addProperty("project", options.project()); snapshot.addProperty("database", options.database());
                snapshot.addProperty("capturedAt", Instant.now().toString()); snapshot.add("documents", documents);
                writeNew(options.backup(), snapshot);
                // Read back the backup before proceeding. Restore remains a separate reviewed procedure.
                if (!JsonParser.parseString(Files.readString(options.backup())).equals(snapshot)) throw new IllegalStateException();
                changes = store.apply(plan);
                report.put("mode", "production-apply-complete"); report.put("changes", changes);
                Files.writeString(options.report(), JSON.toJson(report), StandardOpenOption.TRUNCATE_EXISTING);
            }
            System.out.println(JSON.toJson(Map.of("project", options.project(), "database", options.database(),
                "mode", report.get("mode"), "members", 13, "flowers", 65, "seedLinks", 79,
                "existingUserProfiles", users.size(), "activeAdminProfiles", admins, "changes", changes)));
        }
    }

    /** เขียน JSON ลงไฟล์ใหม่ (สร้างโฟลเดอร์ให้ ถ้ามีไฟล์อยู่แล้วจะล้มเหลว) */
    private static void writeNew(Path path, JsonElement value) throws Exception {
        Files.createDirectories(path.getParent());
        Files.writeString(path, JSON.toJson(value), StandardOpenOption.CREATE_NEW);
    }
    /** สำรองเอกสารของ collection รวม subcollection ลง array (เกิน 5000 รายการโยน error) */
    private static void snapshotCollection(CollectionReference collection, JsonArray result) throws Exception {
        for (com.google.cloud.firestore.DocumentReference reference : collection.listDocuments()) {
            if (result.size() >= 5000) throw new IllegalStateException("BACKUP_REVIEW_SIZE_LIMIT");
            com.google.cloud.firestore.DocumentSnapshot document = reference.get().get(30, TimeUnit.SECONDS);
            if (document.exists()) {
                com.google.gson.JsonObject row = new JsonObject(); row.addProperty("path", reference.getPath());
                row.add("fields", backupValue(document.getData())); result.add(row);
            }
            for (com.google.cloud.firestore.CollectionReference child : reference.listCollections()) snapshotCollection(child, result);
        }
    }
    /** แปลงค่าจาก Firestore เป็น JSON สำหรับสำรอง รองรับ Timestamp, reference, GeoPoint, Blob */
    static JsonElement backupValue(Object value) {
        if (value == null) return JsonNull.INSTANCE;
        if (value instanceof String text) return new JsonPrimitive(text);
        if (value instanceof Boolean flag) return new JsonPrimitive(flag);
        if (value instanceof Number number) return new JsonPrimitive(number);
        if (value instanceof Map<?, ?> map) {
            com.google.gson.JsonObject object = new JsonObject(); map.forEach((k, v) -> object.add(k.toString(), backupValue(v))); return object;
        }
        if (value instanceof List<?> list) {
            com.google.gson.JsonArray array = new JsonArray(); list.forEach(v -> array.add(backupValue(v))); return array;
        }
        com.google.gson.JsonObject typed = new JsonObject();
        if (value instanceof com.google.cloud.Timestamp timestamp) {
            typed.addProperty("$firestoreType", "timestamp"); typed.addProperty("seconds", timestamp.getSeconds()); typed.addProperty("nanos", timestamp.getNanos());
        } else if (value instanceof DocumentReference reference) {
            typed.addProperty("$firestoreType", "reference"); typed.addProperty("path", reference.getPath());
        } else if (value instanceof GeoPoint point) {
            typed.addProperty("$firestoreType", "geoPoint"); typed.addProperty("latitude", point.getLatitude()); typed.addProperty("longitude", point.getLongitude());
        } else if (value instanceof Blob blob) {
            typed.addProperty("$firestoreType", "blob"); typed.addProperty("base64", Base64.getEncoder().encodeToString(blob.toBytes()));
        } else throw new IllegalArgumentException("UNSUPPORTED_BACKUP_TYPE");
        return typed;
    }
}
