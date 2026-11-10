package com.burapa.guildseedfinder.migration;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MigrationPlanTest {
    static JsonObject document(String name, List<String> flowerNames) {
        com.google.gson.Gson gson = new Gson(); com.google.gson.JsonObject root = new JsonObject(); root.addProperty("schemaVersion", 1); root.addProperty("exportedAt", "2026-01-01T00:00:00Z");
        com.google.gson.JsonObject member = new JsonObject(); member.addProperty("legacyId", "m1"); member.addProperty("gameName", name); member.addProperty("nickname", ""); member.addProperty("active", true);
        com.google.gson.JsonArray members = new JsonArray(); members.add(member); root.add("members", members); root.add("flowers", gson.toJsonTree(flowerNames));
        root.add("memberSeeds", gson.toJsonTree(List.of(Map.of("gameName", name, "flowerNames", flowerNames)))); return root;
    }
    @Test void deterministicIdsAndNormalizedDeduplication() {
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(document("Fixture A", List.of("Rose", " ROSE ", "Lily"))), Map.of());
        assertEquals(0, plan.errors()); assertEquals(1, plan.members.size()); assertEquals(2, plan.flowers.size()); assertEquals(2, plan.seedCount());
        assertTrue(plan.duplicates.get("flowers") > 0); assertTrue(plan.duplicates.get("seeds") > 0);
        assertEquals(MigrationPlan.stableMemberId("Fixture A"), plan.members.get("Fixture A").memberId());
    }
    @Test void multipleExportsUnionWithoutDeletingAnySeed() {
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(document("Fixture A", List.of("Rose")), document("Fixture A", List.of("Lily"))), Map.of());
        assertEquals(0, plan.errors()); assertEquals(2, plan.seedCount()); assertTrue(plan.issues.stream().anyMatch(i -> i.code().equals("DIFFERENT_SEED_SETS_UNIONED")));
    }
    @Test void reusedLegacyIdDoesNotMergeDifferentPeople() {
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(document("Fixture A", List.of("Rose")), document("Fixture B", List.of("Lily"))), Map.of());
        assertEquals(0, plan.errors()); assertEquals(2, plan.members.size());
        assertNotEquals(plan.members.get("Fixture A").memberId(), plan.members.get("Fixture B").memberId());
    }
    @Test void conflictingMetadataAndAmbiguousIdentityBlockApply() {
        com.google.gson.JsonObject first = document("Fixture A", List.of("Rose")); com.google.gson.JsonObject second = first.deepCopy(); second.getAsJsonArray("members").get(0).getAsJsonObject().addProperty("active", false);
        assertTrue(MigrationPlan.parse(List.of(first, second), Map.of()).errors() > 0);
        second = first.deepCopy(); second.getAsJsonArray("members").get(0).getAsJsonObject().addProperty("legacyId", "old-id");
        assertTrue(MigrationPlan.parse(List.of(first, second), Map.of()).errors() > 0);
        assertEquals(0, MigrationPlan.parse(List.of(first, second), Map.of("Fixture A", "approved-member-id")).errors());
    }
    @Test void invalidSchemaTypesUnknownFieldsAndUnknownOwnersAreReported() {
        com.google.gson.JsonObject root = document("Fixture A", List.of("Rose")); root.addProperty("schemaVersion", 2); root.addProperty("unexpected", "fixture");
        root.getAsJsonArray("members").get(0).getAsJsonObject().addProperty("active", "true");
        root.getAsJsonArray("memberSeeds").get(0).getAsJsonObject().addProperty("gameName", "Unknown");
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(root), Map.of()); assertTrue(plan.errors() >= 3);
    }
    @Test void memberMappingsMustBeValidUniqueAndKnown() {
        java.util.List<com.google.gson.JsonObject> docs = List.of(document("Fixture A", List.of("Rose")), document("Fixture B", List.of("Lily")));
        assertTrue(MigrationPlan.parse(docs, Map.of("Fixture A", "../bad")).errors() > 0);
        assertTrue(MigrationPlan.parse(docs, Map.of("Fixture A", "same", "Fixture B", "same")).errors() > 0);
        assertTrue(MigrationPlan.parse(docs, Map.of("Unknown", "m1")).errors() > 0);
    }
    @Test void maxSeedsAndMissingCatalogNamesAreNotSilentlyDropped() {
        java.util.List<String> names = java.util.stream.IntStream.range(0, 401).mapToObj(i -> "Fixture flower " + i).toList();
        assertTrue(MigrationPlan.parse(List.of(document("Fixture A", names)), Map.of()).errors() > 0);
        com.google.gson.JsonObject root = document("Fixture A", List.of("Rose")); root.add("flowers", new JsonArray());
        com.burapa.guildseedfinder.migration.MigrationPlan plan = MigrationPlan.parse(List.of(root), Map.of()); assertEquals(1, plan.flowers.size()); assertTrue(plan.warnings() > 0);
    }
    @Test void connectionRejectsMissingRemoteWrongPortAndUrlHostsBeforeSdkInitialization() {
        for (String host : new String[]{null, "", "firestore.googleapis.com:443", "127.0.0.1:8080", "http://127.0.0.1:8083", "localhost.evil:8083"})
            assertThrows(IllegalArgumentException.class, () -> MigrationStore.requireEmulatorHost(host));
        assertEquals("127.0.0.1:8083", MigrationStore.requireEmulatorHost("127.0.0.1:8083"));
    }
}
