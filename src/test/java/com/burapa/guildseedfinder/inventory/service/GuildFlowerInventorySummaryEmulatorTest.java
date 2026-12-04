package com.burapa.guildseedfinder.inventory.service;

import com.burapa.guildseedfinder.inventory.Model.MemberFlowerOwnership;

import com.burapa.guildseedfinder.flower.service.FlowerDao;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryFirestoreDao;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import com.google.cloud.firestore.DocumentSnapshot;
import java.util.concurrent.ExecutorService;

/** สรุปคลังบน Firestore Emulator จริง (127.0.0.1:8083 เท่านั้น ไม่มี credential ของ production) */
@EnabledIfEnvironmentVariable(named = "RUN_TRANSACTION_EMULATOR_TEST", matches = "true")
class GuildFlowerInventorySummaryEmulatorTest {
    static Firestore db;

    @BeforeAll static void connect() {
        if (!"127.0.0.1:8083".equals(System.getenv("FIRESTORE_EMULATOR_HOST"))
                || System.getenv("GOOGLE_APPLICATION_CREDENTIALS") != null)
            throw new IllegalStateException("Summary tests require the loopback emulator and no external credential");
        db = FirestoreOptions.newBuilder().setProjectId("burapa-ed6dd").setEmulatorHost("127.0.0.1:8083").build().getService();
    }
    @AfterAll static void close() throws Exception { if (db != null) db.close(); }

    /**
     * ส่งผลจาก member กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    static String member() throws Exception {
        String id = "summary-" + UUID.randomUUID();
        db.collection("members").document(id).create(Map.of("gameName", "Synthetic summary fixture",
                "active", true, "seedVersion", 0L)).get(10, TimeUnit.SECONDS);
        return id;
    }
    /**
     * ส่งผลจาก flower กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    static String flower() {
        return new FlowerService(new FlowerDao(db)).create("summary flower " + UUID.randomUUID(), "summary-fixture").flowerId();
    }
    /**
     * ส่งผลจาก summarised กลับให้ส่วนที่เรียกใช้
     *
     * @param memberId รหัสสมาชิก
     * @return รายการข้อความ
     */
    static List<String> summarised(String memberId) {
        return new GuildFlowerInventoryFirestoreDao(db).listOwnership().stream().filter(seed -> seed.memberId().equals(memberId))
                .map(MemberFlowerOwnership::flowerId).sorted().toList();
    }
    /**
     * ส่งผลจาก stored กลับให้ส่วนที่เรียกใช้
     *
     * @param memberId รหัสสมาชิก
     * @return รายการข้อความ
     */
    static List<String> stored(String memberId) {
        return new MemberFlowerInventoryFirestoreDao(db).load(memberId).flowerIds();
    }
    /**
     * เรียก document.exists แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    static Map<String, Object> summaryDocument() throws Exception {
        DocumentSnapshot document = GuildFlowerInventoryFirestoreSummary.reference(db).get().get(10, TimeUnit.SECONDS);
        return document.exists() ? document.getData() : Map.of();
    }

    /** ทดสอบกรณี missingSummaryIsRebuiltFromRealSeedsAndMarkedComplete */
    @Test void missingSummaryIsRebuiltFromRealSeedsAndMarkedComplete() throws Exception {
        String member = member(); String a = flower(); String b = flower();
        new MemberFlowerInventoryFirestoreDao(db).save(member, 0, List.of(a, b));
        GuildFlowerInventoryFirestoreSummary.reference(db).delete().get(10, TimeUnit.SECONDS);

        assertEquals(List.of(a, b).stream().sorted().toList(), summarised(member));
        assertEquals(Boolean.TRUE, summaryDocument().get("complete"));
    }

    /** ทดสอบกรณี eachSaveReplacesOnlyThatMembersEntry */
    @Test void eachSaveReplacesOnlyThatMembersEntry() throws Exception {
        String first = member(); String second = member(); String a = flower(); String b = flower();
        summarised(first); // ensure a complete summary exists
        new MemberFlowerInventoryFirestoreDao(db).save(first, 0, List.of(a, b));
        new MemberFlowerInventoryFirestoreDao(db).save(second, 0, List.of(b));
        new MemberFlowerInventoryFirestoreDao(db).save(first, 1, List.of(b));

        assertEquals(List.of(b), summarised(first));
        assertEquals(List.of(b), summarised(second));
        assertEquals(Boolean.TRUE, summaryDocument().get("complete"));
    }

    /** ทดสอบกรณี markStaleMakesTheNextReadRebuild */
    @Test void markStaleMakesTheNextReadRebuild() throws Exception {
        String member = member(); String a = flower();
        summarised(member);
        db.runTransaction(tx -> { GuildFlowerInventoryFirestoreSummary.markStale(tx, db); return null; }).get(10, TimeUnit.SECONDS);
        assertEquals(Boolean.FALSE, summaryDocument().get("complete"));
        // write a seed directly, as a migration would, then read
        db.collection("members").document(member).collection("seeds").document(a)
                .create(Map.of("flowerId", a)).get(10, TimeUnit.SECONDS);
        assertEquals(List.of(a), summarised(member));
        assertEquals(Boolean.TRUE, summaryDocument().get("complete"));
    }

    /** ทดสอบกรณี rebuildRacingASaveNeverLeavesTheSummaryBehind */
    @Test void rebuildRacingASaveNeverLeavesTheSummaryBehind() throws Exception {
        for (int round = 0; round < 3; round++) {
            String member = member(); String a = flower(); String b = flower();
            new MemberFlowerInventoryFirestoreDao(db).save(member, 0, List.of(a));
            db.runTransaction(tx -> { GuildFlowerInventoryFirestoreSummary.markStale(tx, db); return null; }).get(10, TimeUnit.SECONDS);
            try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
                CountDownLatch start = new CountDownLatch(1);
                ArrayList<Future<?>> futures = new ArrayList<Future<?>>();
                futures.add(pool.submit(() -> { start.await(); return new GuildFlowerInventoryFirestoreDao(db).listOwnership(); }));
                futures.add(pool.submit(() -> { start.await(); return new MemberFlowerInventoryFirestoreDao(db).save(member, 1, List.of(a, b)); }));
                start.countDown();
                for (Future<?> future : futures) future.get(60, TimeUnit.SECONDS);
            }
            assertEquals(stored(member), summarised(member), "round " + round);
        }
    }
}
