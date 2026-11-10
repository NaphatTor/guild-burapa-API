package com.burapa.guildseedfinder.migration;

import com.google.cloud.Timestamp;
import com.google.cloud.firestore.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic fixtures only. No production restore command is exposed. */
@EnabledIfEnvironmentVariable(named="RUN_BACKUP_RESTORE_EMULATOR_TEST", matches="true")
class BackupRestoreEmulatorTest {
    private static Object decode(JsonElement value, Firestore db) {
        if (value.isJsonNull()) return null;
        if (value.isJsonArray()) { java.util.ArrayList<Object> list = new ArrayList<>(); value.getAsJsonArray().forEach(v -> list.add(decode(v, db))); return list; }
        if (value.isJsonPrimitive()) {
            com.google.gson.JsonPrimitive p = value.getAsJsonPrimitive();
            if (p.isBoolean()) return p.getAsBoolean();
            if (p.isString()) return p.getAsString();
            if (p.getAsBigDecimal().scale() <= 0) return p.getAsLong();
            return p.getAsDouble();
        }
        com.google.gson.JsonObject object = value.getAsJsonObject();
        if (object.has("$firestoreType")) return switch (object.get("$firestoreType").getAsString()) {
            case "timestamp" -> Timestamp.ofTimeSecondsAndNanos(object.get("seconds").getAsLong(), object.get("nanos").getAsInt());
            case "reference" -> db.document(object.get("path").getAsString());
            case "geoPoint" -> new GeoPoint(object.get("latitude").getAsDouble(), object.get("longitude").getAsDouble());
            case "blob" -> Blob.fromBytes(Base64.getDecoder().decode(object.get("base64").getAsString()));
            default -> throw new IllegalArgumentException("Unsupported snapshot tag");
        };
        java.util.HashMap<String,Object> map = new HashMap<String, Object>(); object.entrySet().forEach(e -> map.put(e.getKey(), decode(e.getValue(), db))); return map;
    }

    private static void restore(Firestore db, Map<String, JsonElement> backup) throws Exception {
        db.runTransaction(tx -> {
                java.util.ArrayList<com.google.cloud.firestore.DocumentSnapshot> current = new ArrayList<DocumentSnapshot>();
                for (String path : backup.keySet()) current.add(tx.get(db.document(path)).get());
                int i = 0;
                for (java.util.Map.Entry<String,com.google.gson.JsonElement> row : backup.entrySet()) {
                    @SuppressWarnings("unchecked") java.util.Map<String,Object> fields = (Map<String, Object>) decode(row.getValue(), db);
                    com.google.cloud.firestore.DocumentSnapshot before = current.get(i++);
                    if (before.exists() && row.getValue().equals(ProductionMigrationCli.backupValue(before.getData()))) continue;
                    if (before.exists()) tx.set(db.document(row.getKey()), fields);
                    else tx.create(db.document(row.getKey()), fields);
                }
                return null;
            }).get(10, TimeUnit.SECONDS);
    }

    @Test void snapshotRestoreReadbackRerunAndConcurrentWriterProtection() throws Exception {
        try (com.google.cloud.firestore.Firestore db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
            String id = "restore-fixture-" + UUID.randomUUID();
            com.google.cloud.firestore.DocumentReference member = db.document("members/" + id);
            com.google.cloud.firestore.DocumentReference seed = member.collection("seeds").document(id);
            com.google.cloud.firestore.DocumentReference unrelated = db.document("members/" + id + "-unrelated");
            java.util.HashMap<String,Object> original = new HashMap<String, Object>();
            original.put("gameName", "Synthetic restore fixture"); original.put("nickname", null);
            original.put("active", true); original.put("seedVersion", 7L);
            original.put("updatedAt", Timestamp.ofTimeSecondsAndNanos(123456, 789123456));
            original.put("typed", List.of(new GeoPoint(13.7, 100.5), Blob.fromBytes(new byte[]{1,2,3}), member));
            com.google.cloud.firestore.WriteBatch initial = db.batch(); initial.create(member, original); initial.create(seed, Map.of("flowerId", id));
            initial.create(unrelated, Map.of("gameName", "Untouched synthetic fixture", "seedVersion", 99L)); initial.commit().get(10, TimeUnit.SECONDS);
            java.util.LinkedHashMap<String,com.google.gson.JsonElement> backup = new LinkedHashMap<String, JsonElement>();
            for (com.google.cloud.firestore.DocumentReference ref : List.of(member, seed)) backup.put(ref.getPath(), ProductionMigrationCli.backupValue(ref.get().get(10, TimeUnit.SECONDS).getData()));
            com.google.cloud.firestore.DocumentSnapshot untouched = unrelated.get().get(10, TimeUnit.SECONDS);
            com.google.cloud.firestore.WriteBatch changed = db.batch(); changed.update(member, Map.of("seedVersion", 8L, "nickname", "Changed fixture"));
            changed.delete(seed); changed.commit().get(10, TimeUnit.SECONDS);
            // Reviewed exact paths only. Transaction reads everything before restoring; never sweeps a collection.
            restore(db, backup);
            for (java.util.Map.Entry<String,com.google.gson.JsonElement> row : backup.entrySet()) assertEquals(row.getValue(), ProductionMigrationCli.backupValue(db.document(row.getKey()).get().get(10, TimeUnit.SECONDS).getData()));
            assertEquals(untouched.getData(), unrelated.get().get(10, TimeUnit.SECONDS).getData());
            assertEquals(untouched.getUpdateTime(), unrelated.get().get(10, TimeUnit.SECONDS).getUpdateTime());
            // Identical rerun is read-only and leaves update times/version unchanged.
            com.google.cloud.firestore.DocumentSnapshot restored = member.get().get(10, TimeUnit.SECONDS);
            assertEquals(backup.get(member.getPath()), ProductionMigrationCli.backupValue(restored.getData()));
            assertEquals(7L, restored.getLong("seedVersion"));
            restore(db, backup);
            assertEquals(restored.getUpdateTime(), member.get().get(10, TimeUnit.SECONDS).getUpdateTime());
            // A stale operator precondition must fail rather than overwrite a new writer.
            member.update(Map.of("nickname", "Concurrent fixture writer")).get(10, TimeUnit.SECONDS);
            @SuppressWarnings("unchecked") java.util.Map<String,Object> staleFields = (Map<String, Object>) decode(backup.get(member.getPath()), db);
            com.google.cloud.firestore.WriteBatch stale = db.batch(); stale.update(member, staleFields, Precondition.updatedAt(restored.getUpdateTime()));
            assertThrows(Exception.class, () -> stale.commit().get(10, TimeUnit.SECONDS));
            assertEquals("Concurrent fixture writer", member.get().get(10, TimeUnit.SECONDS).getString("nickname"));
            // Restore the synthetic concurrent change using a fresh, reviewed precondition too.
            com.google.cloud.firestore.DocumentSnapshot latest = member.get().get(10, TimeUnit.SECONDS);
            com.google.cloud.firestore.WriteBatch finish = db.batch(); finish.update(member, staleFields, Precondition.updatedAt(latest.getUpdateTime())); finish.commit().get(10, TimeUnit.SECONDS);
            assertEquals(backup.get(member.getPath()), ProductionMigrationCli.backupValue(member.get().get(10, TimeUnit.SECONDS).getData()));
            assertEquals(1, member.collection("seeds").get().get(10, TimeUnit.SECONDS).size());
        }
    }
}
