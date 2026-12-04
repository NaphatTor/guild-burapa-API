package com.burapa.guildseedfinder.performance.service;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.google.gson.JsonObject;

/** The offline {@code --payload} hand-over file: only mapped members, no departed names, never overwrites a file. */
class PerformanceImportPayloadTest {
    @TempDir Path temp;

    /** ทดสอบกรณี payloadHoldsOnlyMappedMembersAndIsNeverOverwritten */
    @Test
    void payloadHoldsOnlyMappedMembersAndIsNeverOverwritten() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("migration-private"));
        Path master = folder.resolve("master.csv"), donations = folder.resolve("donations.csv"), mapping = folder.resolve("mapping.json");
        Files.writeString(master, PerformanceImportPlanTest.MASTER, StandardCharsets.UTF_8);
        Files.writeString(donations, PerformanceImportPlanTest.DONATIONS, StandardCharsets.UTF_8);
        LinkedHashMap<String,Object> members = new LinkedHashMap<String, Object>(PerformanceImportPlanTest.members("alpha-id", "beta-id"));
        Files.writeString(mapping, new Gson().newBuilder().serializeNulls().create()
                .toJson(Map.of("members", members, "donationColumns", PerformanceImportPlanTest.COLUMNS)), StandardCharsets.UTF_8);
        Path payload = folder.resolve("payload.json");
        String[] arguments = {"--master", master.toString(), "--donations", donations.toString(), "--mapping", mapping.toString(),
                "--report", folder.resolve("report.json").toString(), "--payload", payload.toString()};

        assertEquals(0, PerformanceImportCli.run(arguments));

        String text = Files.readString(payload, StandardCharsets.UTF_8);
        JsonObject body = JsonParser.parseString(text).getAsJsonObject();
        assertEquals(3, body.getAsJsonArray("rounds").size());
        assertEquals(3, body.getAsJsonObject("scores").size());
        assertEquals(2, body.getAsJsonObject("donations").size());
        assertTrue(text.contains("alpha-id") && text.contains("beta-id"));
        assertFalse(text.contains("Gone") || text.contains("Skip"), "departed and skipped names never reach the payload");
        assertFalse(text.contains("CLEAR"));
        long firstRoundEntries = body.getAsJsonObject("scores").getAsJsonArray("1").size();
        assertEquals(2, firstRoundEntries);

        // Same path again: refused, the earlier file stays untouched.
        String before = Files.readString(payload, StandardCharsets.UTF_8);
        String[] again = arguments.clone();
        again[7] = folder.resolve("report-2.json").toString();
        assertEquals(2, PerformanceImportCli.run(again));
        assertEquals(before, Files.readString(payload, StandardCharsets.UTF_8));
    }
}
