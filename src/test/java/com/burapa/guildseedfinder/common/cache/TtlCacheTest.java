package com.burapa.guildseedfinder.common.cache;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import java.time.ZoneId;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

class TtlCacheTest {
    /** นาฬิกาที่เลื่อนเวลาเองได้ */
    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-10-29T00:00:00Z");
        /**
         * อ่านค่าในส่วน Zone
         *
         * @return ค่าชนิด ZoneOffset
         */
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        /**
         * ส่งผลจาก withZone กลับให้ส่วนที่เรียกใช้
         *
         * @param zone ค่า zone ชนิด ZoneId ที่เมธอดรับมา
         * @return ค่าชนิด Clock
         */
        @Override public Clock withZone(ZoneId zone) { return this; }
        /**
         * ส่งผลจาก instant กลับให้ส่วนที่เรียกใช้
         *
         * @return วันและเวลา
         */
        @Override public Instant instant() { return now; }
    }

    private final MovableClock clock = new MovableClock();
    private final AtomicInteger loads = new AtomicInteger();
    private final TtlCache<String> cache = new TtlCache<>(Duration.ofMinutes(5), clock);

    /**
     * ส่งผลจาก load กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    private String load() { return "v" + loads.incrementAndGet(); }

    /** ทดสอบกรณี servesTheStoredValueUntilItExpires */
    @Test
    void servesTheStoredValueUntilItExpires() {
        assertEquals("v1", cache.get(this::load));
        clock.now = clock.now.plusSeconds(299);
        assertEquals("v1", cache.get(this::load));
        clock.now = clock.now.plusSeconds(1);
        assertEquals("v2", cache.get(this::load));
        assertEquals(2, loads.get());
    }

    /** ทดสอบกรณี invalidateForcesTheNextReadToLoad */
    @Test
    void invalidateForcesTheNextReadToLoad() {
        cache.get(this::load);
        cache.invalidate();
        assertEquals("v2", cache.get(this::load));
    }

    /** ทดสอบกรณี aLoadThatOverlapsAnInvalidateIsReturnedButNotStored */
    @Test
    void aLoadThatOverlapsAnInvalidateIsReturnedButNotStored() {
        assertEquals("stale", cache.get(() -> { cache.invalidate(); return "stale"; }));
        assertEquals("v1", cache.get(this::load));
        assertEquals("v1", cache.get(this::load));
    }

    /** ทดสอบกรณี aFailedLoadStoresNothing */
    @Test
    void aFailedLoadStoresNothing() {
        assertThrows(IllegalStateException.class, () -> cache.get(() -> { throw new IllegalStateException(); }));
        assertEquals("v1", cache.get(this::load));
    }

    /** ทดสอบกรณี simultaneousMissesShareOneLoad */
    @Test
    void simultaneousMissesShareOneLoad() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<String> first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                return load();
            }));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            Future<String> second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100); // second is now waiting on the first load
            release.countDown();
            assertEquals("v1", first.get(5, TimeUnit.SECONDS));
            assertEquals("v1", second.get(5, TimeUnit.SECONDS));
        }
        assertEquals(1, loads.get());
    }

    /** ทดสอบกรณี aWaiterGetsTheSameFailureAndNothingIsStored */
    @Test
    void aWaiterGetsTheSameFailureAndNothingIsStored() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<String> first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                throw new IllegalArgumentException("down");
            }));
            assertTrue(entered.await(5, TimeUnit.SECONDS));
            Future<String> second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100);
            release.countDown();
            ExecutionException firstFailure = assertThrows(ExecutionException.class, () -> first.get(5, TimeUnit.SECONDS));
            ExecutionException secondFailure = assertThrows(ExecutionException.class, () -> second.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, firstFailure.getCause());
            assertInstanceOf(IllegalArgumentException.class, secondFailure.getCause());
        }
        assertEquals(0, loads.get());
        assertEquals("v1", cache.get(this::load));
    }

    /** ทดสอบกรณี zeroTtlDisablesCaching */
    @Test
    void zeroTtlDisablesCaching() {
        TtlCache<String> disabled = new TtlCache<String>(Duration.ZERO, clock);
        disabled.get(this::load);
        disabled.get(this::load);
        assertEquals(2, loads.get());
    }

    /** ทดสอบกรณี eachChangeClearsOnlyTheListsItAffects */
    @Test
    void eachChangeClearsOnlyTheListsItAffects() {
        ApiReadCaches caches = new ApiReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger[] counts = new AtomicInteger[ApiReadCaches.Key.values().length];
        for (int i = 0; i < counts.length; i++) counts[i] = new AtomicInteger();
        Runnable readAll = () -> {
            for (ApiReadCaches.Key key : ApiReadCaches.Key.values())
                caches.get(key, () -> counts[key.ordinal()].incrementAndGet());
        };
        // Order of counts: FLOWERS, MEMBERS, INVENTORY, PERFORMANCE
        readAll.run();
        caches.seedsChanged(); readAll.run();
        assertArrayEquals(new int[] { 1, 2, 2, 1 }, values(counts)); // MemberSummary carries seedVersion
        caches.flowersChanged(); readAll.run();
        assertArrayEquals(new int[] { 2, 2, 3, 1 }, values(counts));
        caches.membersChanged(); readAll.run();
        assertArrayEquals(new int[] { 2, 3, 4, 2 }, values(counts));
        caches.performanceChanged(); readAll.run();
        assertArrayEquals(new int[] { 2, 3, 4, 3 }, values(counts));
    }

    /** ทดสอบกรณี partsOfOneKeyAreCachedSeparatelyAndClearedTogether */
    @Test
    void partsOfOneKeyAreCachedSeparatelyAndClearedTogether() {
        ApiReadCaches caches = new ApiReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger loads = new AtomicInteger();
        caches.get(ApiReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ApiReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ApiReadCaches.Key.PERFORMANCE, "b", loads::incrementAndGet);
        assertEquals(2, loads.get());
        caches.performanceChanged();
        caches.get(ApiReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ApiReadCaches.Key.PERFORMANCE, "b", loads::incrementAndGet);
        assertEquals(4, loads.get());
    }

    /** ทดสอบกรณี tooManyPartsResetTheKeyInsteadOfGrowingWithoutLimit */
    @Test
    void tooManyPartsResetTheKeyInsteadOfGrowingWithoutLimit() {
        ApiReadCaches caches = new ApiReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger loads = new AtomicInteger();
        for (int i = 0; i < ApiReadCaches.MAX_PARTS; i++) caches.get(ApiReadCaches.Key.PERFORMANCE, i, loads::incrementAndGet);
        caches.get(ApiReadCaches.Key.PERFORMANCE, 0, loads::incrementAndGet);
        assertEquals(ApiReadCaches.MAX_PARTS, loads.get()); // still cached below the limit
        caches.get(ApiReadCaches.Key.PERFORMANCE, "one-more", loads::incrementAndGet);
        caches.get(ApiReadCaches.Key.PERFORMANCE, 0, loads::incrementAndGet);
        assertEquals(ApiReadCaches.MAX_PARTS + 2, loads.get()); // the reset dropped part 0
    }

    /**
     * ส่งผลจาก values กลับให้ส่วนที่เรียกใช้
     *
     * @param counts ค่า counts ชนิด AtomicInteger[] ที่เมธอดรับมา
     * @return ค่าชนิด int[]
     */
    private static int[] values(AtomicInteger[] counts) {
        int[] result = new int[counts.length];
        for (int i = 0; i < counts.length; i++) result[i] = counts[i].get();
        return result;
    }
}
