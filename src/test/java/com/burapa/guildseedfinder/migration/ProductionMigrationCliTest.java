package com.burapa.guildseedfinder.migration;

import com.google.cloud.Timestamp;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ProductionMigrationCliTest {
    @TempDir Path temporary;
    private Path input() throws Exception {
        Path path = temporary.resolve("fixture.json");
        if (!Files.exists(path)) Files.writeString(path, new Gson().toJson(starter()));
        return path;
    }
    private JsonObject starter() {
        com.google.gson.JsonObject root = MigrationPlanTest.document("Fixture 0", List.of("Flower 0"));
        com.google.gson.JsonArray members = new JsonArray(); com.google.gson.JsonArray seeds = new JsonArray(); com.google.gson.JsonArray flowers = new JsonArray();
        for (int i = 0; i < 65; i++) flowers.add("Flower " + i);
        for (int i = 0; i < 13; i++) {
            com.google.gson.JsonObject fixture = MigrationPlanTest.document("Fixture " + i, java.util.stream.IntStream.range(0, i == 0 ? 7 : 6)
                .mapToObj(n -> "Flower " + n).toList());
            com.google.gson.JsonObject member = fixture.getAsJsonArray("members").get(0).getAsJsonObject(); member.addProperty("legacyId", "fixture-" + i);
            members.add(member); seeds.add(fixture.getAsJsonArray("memberSeeds").get(0));
        }
        root.add("members", members); root.add("flowers", flowers); root.add("memberSeeds", seeds); return root;
    }
    private String[] arguments(String... extra) throws Exception {
        java.util.ArrayList<String> args = new ArrayList<>(List.of("--project", "burapa-ed6dd", "--database", "(default)", "--input", input().toString(),
            "--sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input()))),
            "--report", temporary.resolve("migration-private/report.json").toString()));
        args.addAll(List.of(extra)); return args.toArray(String[]::new);
    }
    @Test void defaultsToDryRunAndAcceptsOnlyConfirmedStarterWithoutLoadingCredentials() throws Exception {
        com.burapa.guildseedfinder.migration.ProductionMigrationCli.Options options = ProductionMigrationCli.parse(arguments(), Map.of());
        assertFalse(options.apply()); assertNull(options.backup());
        com.burapa.guildseedfinder.migration.MigrationPlan plan = ProductionMigrationCli.readStarter(options);
        assertEquals(13, plan.members.size()); assertEquals(65, plan.flowers.size()); assertEquals(79, plan.seedCount());
        assertEquals(MigrationPlan.stableMemberId("Fixture 0"), plan.members.get("Fixture 0").memberId());
        assertFalse(Files.exists(options.report()));
    }
    @Test void missingWrongOrAmbiguousTargetsFailBeforeAnySdkUse() throws Exception {
        for (String[] pair : new String[][]{{"--project", "other-project"}, {"--database", "other-database"}}) {
            String[] args = arguments();
            for (int i = 0; i < args.length; i++) if (args[i].equals(pair[0])) args[i+1] = pair[1];
            assertThrows(Exception.class, () -> ProductionMigrationCli.parse(args, Map.of()));
        }
        assertThrows(Exception.class, () -> ProductionMigrationCli.parse(new String[]{"--apply"}, Map.of()));
        assertThrows(Exception.class, () -> ProductionMigrationCli.parse(arguments("--project", "burapa-ed6dd"), Map.of()));
    }
    @Test void anyEmulatorVariableBlocksLiveTargetWhileOriginalEmulatorGuardRemainsStrict() throws Exception {
        for (String key : List.of("FIRESTORE_EMULATOR_HOST", "FIREBASE_AUTH_EMULATOR_HOST"))
            assertThrows(Exception.class, () -> ProductionMigrationCli.parse(arguments(), Map.of(key, "127.0.0.1:8083")));
        assertThrows(IllegalArgumentException.class, () -> MigrationStore.connect("firestore.googleapis.com:443"));
    }
    @Test void changedInputFailsPinnedHashAndApplyRequiresSeparateNewBackup() throws Exception {
        String[] pinned = arguments(); Files.writeString(input(), "{}");
        assertThrows(Exception.class, () -> ProductionMigrationCli.parse(pinned, Map.of()));
        assertThrows(Exception.class, () -> ProductionMigrationCli.parse(arguments("--apply"), Map.of()));
        assertThrows(Exception.class, () -> ProductionMigrationCli.parse(arguments("--apply", "--backup",
            temporary.resolve("migration-private/report.json").toString()), Map.of()));
    }
    @Test void reportsAndBackupsCannotOverwriteExistingFilesOrEnterGit() throws Exception {
        Path git = temporary.resolve("checkout"); Files.createDirectories(git.resolve(".git"));
        assertThrows(Exception.class, () -> ProductionMigrationCli.privateOutput(git.resolve("migration-private/report.json")));
        Path existing = temporary.resolve("migration-private/existing.json"); Files.createDirectories(existing.getParent()); Files.writeString(existing, "keep");
        assertThrows(Exception.class, () -> ProductionMigrationCli.privateOutput(existing));
        assertEquals("keep", Files.readString(existing));
        assertThrows(Exception.class, () -> ProductionMigrationCli.privateOutput(temporary.resolve("public-report.json")));
    }
    @Test void malformedOrDifferentStarterSetsFailEvenWhenHashMatches() throws Exception {
        Files.writeString(input(), "{}");
        com.burapa.guildseedfinder.migration.ProductionMigrationCli.Options options = ProductionMigrationCli.parse(arguments(), Map.of());
        assertThrows(Exception.class, () -> ProductionMigrationCli.readStarter(options));
        com.google.gson.JsonObject duplicate = starter(); duplicate.getAsJsonArray("flowers").add("Flower 0"); Files.writeString(input(), duplicate.toString());
        com.burapa.guildseedfinder.migration.ProductionMigrationCli.Options duplicateOptions = ProductionMigrationCli.parse(arguments(), Map.of());
        assertThrows(Exception.class, () -> ProductionMigrationCli.readStarter(duplicateOptions));
    }
    @Test void backupKeepsNanosecondsAndNullsWithoutReflectingOverSdkObjects() {
        com.google.gson.JsonObject value = ProductionMigrationCli.backupValue(new HashMap<>() {{ put("time", Timestamp.ofTimeSecondsAndNanos(123, 456)); put("nickname", null); }}).getAsJsonObject();
        assertEquals(123, value.getAsJsonObject("time").get("seconds").getAsLong());
        assertEquals(456, value.getAsJsonObject("time").get("nanos").getAsInt());
        assertTrue(value.get("nickname").isJsonNull());
        assertThrows(IllegalArgumentException.class, () -> ProductionMigrationCli.backupValue(new Object()));
    }
}
