package com.burapa.guildseedfinder.migration;

import com.google.cloud.firestore.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Opt-in: only the existing loopback Firestore Emulator at 8083. Fixtures are synthetic and never deleted. */
@EnabledIfEnvironmentVariable(named="RUN_MIGRATION_EMULATOR_TEST", matches="true")
class MigrationEmulatorTest {
    @Test void dryRunApplyRerunUnionAndMetadataPreservation() throws Exception {
        String suffix = UUID.randomUUID().toString();
        java.util.ArrayList<com.google.gson.JsonObject> documents = new ArrayList<JsonObject>();
        java.util.List<String> flowerNames = java.util.stream.IntStream.range(0, 5).mapToObj(i -> "Migration fixture " + suffix + " flower " + i).toList();
        for (int i = 0; i < 3; i++) documents.add(MigrationPlanTest.document("Migration fixture " + suffix + " member " + i,
            List.of(flowerNames.get(i), flowerNames.get(i+2))));
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(documents, Map.of()); assertEquals(0, plan.errors());
        try (com.google.cloud.firestore.Firestore db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
            com.burapa.guildseedfinder.migration.MigrationStore store = new MigrationStore(db);
            com.burapa.guildseedfinder.migration.MigrationStore.Result first = store.inspect(plan); assertEquals(3, first.members().created()); assertEquals(5, first.flowers().created()); assertEquals(6, first.seeds().created());
            for (com.burapa.guildseedfinder.migration.MigrationPlan.Member member : plan.members.values()) assertFalse(db.collection("members").document(member.memberId()).get().get(10, TimeUnit.SECONDS).exists());
            long usersBefore = db.collection("users").get().get(10, TimeUnit.SECONDS).size();
            com.burapa.guildseedfinder.migration.MigrationStore.Result written = store.apply(plan); assertEquals(3, written.members().created()); assertEquals(5, written.flowers().created()); assertEquals(6, written.seeds().created());
            com.burapa.guildseedfinder.migration.MigrationPlan.Member selected = plan.members.values().iterator().next(); com.google.cloud.firestore.DocumentReference ref = db.collection("members").document(selected.memberId());
            com.google.cloud.firestore.DocumentSnapshot before = ref.get().get(10, TimeUnit.SECONDS); long version = before.getLong("seedVersion");
            com.burapa.guildseedfinder.migration.MigrationStore.Result replay = store.apply(MigrationPlan.parse(documents, Map.of()));
            assertEquals(0, replay.members().created()); assertEquals(0, replay.members().updated()); assertEquals(0, replay.flowers().created()); assertEquals(0, replay.seeds().created());
            assertEquals(before.getData(), ref.get().get(10, TimeUnit.SECONDS).getData());
            ref.update(Map.of("active", false, "nickname", "Preserve fixture nickname")).get(10, TimeUnit.SECONDS);
            com.google.gson.JsonObject extraDoc = MigrationPlanTest.document(selected.gameName(), List.of("Migration extra " + suffix));
            com.burapa.guildseedfinder.migration.MigrationPlan unionPlan = MigrationPlan.parse(List.of(extraDoc), Map.of());
            com.burapa.guildseedfinder.migration.MigrationStore.Result changed = store.apply(unionPlan); assertEquals(1, changed.seeds().created());
            com.google.cloud.firestore.DocumentSnapshot after = ref.get().get(10, TimeUnit.SECONDS);
            assertEquals(false, after.getBoolean("active")); assertEquals("Preserve fixture nickname", after.getString("nickname"));
            assertEquals(version + 1, after.getLong("seedVersion")); assertEquals(3, ref.collection("seeds").get().get(10, TimeUnit.SECONDS).size());
            assertEquals(usersBefore, db.collection("users").get().get(10, TimeUnit.SECONDS).size());
            // A same-name pre-existing member with a different ID requires explicit mapping, never a duplicate.
            com.google.gson.JsonObject remapDoc = MigrationPlanTest.document(selected.gameName(), List.of(flowerNames.get(0)));
            com.burapa.guildseedfinder.migration.MigrationPlan mapped = MigrationPlan.parse(List.of(remapDoc), Map.of(selected.gameName(), selected.memberId()));
            assertEquals(0, store.inspect(mapped).members().created());
        }
    }
}
