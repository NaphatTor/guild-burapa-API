package com.burapa.guildseedfinder.migration;

import com.google.cloud.firestore.*;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import java.util.stream.IntStream;

/** Opt-in: only the existing loopback Firestore Emulator at 8083. Fixtures are synthetic and never deleted. */
@EnabledIfEnvironmentVariable(named="RUN_MIGRATION_EMULATOR_TEST", matches="true")
class MigrationEmulatorTest {
    /** ทดสอบกรณี dryRunApplyRerunUnionAndMetadataPreservation */
    @Test void dryRunApplyRerunUnionAndMetadataPreservation() throws Exception {
        String suffix = UUID.randomUUID().toString();
        ArrayList<JsonObject> documents = new ArrayList<JsonObject>();
        List<String> flowerNames = IntStream.range(0, 5).mapToObj(i -> "Migration fixture " + suffix + " flower " + i).toList();
        for (int i = 0; i < 3; i++) documents.add(MigrationPlanTest.document("Migration fixture " + suffix + " member " + i,
            List.of(flowerNames.get(i), flowerNames.get(i+2))));
        MigrationPlan plan = MigrationPlan.parse(documents, Map.of()); assertEquals(0, plan.errors());
        try (Firestore db = MigrationStore.connect(System.getenv("FIRESTORE_EMULATOR_HOST"))) {
            MigrationStore store = new MigrationStore(db);
            MigrationStore.Result first = store.inspect(plan); assertEquals(3, first.members().created()); assertEquals(5, first.flowers().created()); assertEquals(6, first.seeds().created());
            for (MigrationPlan.Member member : plan.members.values()) assertFalse(db.collection("members").document(member.memberId()).get().get(10, TimeUnit.SECONDS).exists());
            long usersBefore = db.collection("users").get().get(10, TimeUnit.SECONDS).size();
            MigrationStore.Result written = store.apply(plan); assertEquals(3, written.members().created()); assertEquals(5, written.flowers().created()); assertEquals(6, written.seeds().created());
            MigrationPlan.Member selected = plan.members.values().iterator().next(); DocumentReference ref = db.collection("members").document(selected.memberId());
            DocumentSnapshot before = ref.get().get(10, TimeUnit.SECONDS); long version = before.getLong("seedVersion");
            MigrationStore.Result replay = store.apply(MigrationPlan.parse(documents, Map.of()));
            assertEquals(0, replay.members().created()); assertEquals(0, replay.members().updated()); assertEquals(0, replay.flowers().created()); assertEquals(0, replay.seeds().created());
            assertEquals(before.getData(), ref.get().get(10, TimeUnit.SECONDS).getData());
            ref.update(Map.of("active", false, "nickname", "Preserve fixture nickname")).get(10, TimeUnit.SECONDS);
            JsonObject extraDoc = MigrationPlanTest.document(selected.gameName(), List.of("Migration extra " + suffix));
            MigrationPlan unionPlan = MigrationPlan.parse(List.of(extraDoc), Map.of());
            MigrationStore.Result changed = store.apply(unionPlan); assertEquals(1, changed.seeds().created());
            DocumentSnapshot after = ref.get().get(10, TimeUnit.SECONDS);
            assertEquals(false, after.getBoolean("active")); assertEquals("Preserve fixture nickname", after.getString("nickname"));
            assertEquals(version + 1, after.getLong("seedVersion")); assertEquals(3, ref.collection("seeds").get().get(10, TimeUnit.SECONDS).size());
            assertEquals(usersBefore, db.collection("users").get().get(10, TimeUnit.SECONDS).size());
            // A same-name pre-existing member with a different ID requires explicit mapping, never a duplicate.
            JsonObject remapDoc = MigrationPlanTest.document(selected.gameName(), List.of(flowerNames.get(0)));
            MigrationPlan mapped = MigrationPlan.parse(List.of(remapDoc), Map.of(selected.gameName(), selected.memberId()));
            assertEquals(0, store.inspect(mapped).members().created());
        }
    }
}
