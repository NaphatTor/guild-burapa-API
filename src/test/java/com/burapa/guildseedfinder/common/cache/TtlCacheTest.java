package com.burapa.guildseedfinder.common.cache;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TtlCacheTest {
    /** นาฬิกาที่เลื่อนเวลาเองได้ */
    static final class MovableClock extends Clock {
        Instant now = Instant.parse("2026-10-29T00:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MovableClock clock = new MovableClock();
    private final AtomicInteger loads = new AtomicInteger();
    private final TtlCache<String> cache = new TtlCache<>(Duration.ofMinutes(5), clock);

    private String load() { return "v" + loads.incrementAndGet(); }

    @Test
    void servesTheStoredValueUntilItExpires() {
        assertEquals("v1", cache.get(this::load));
        clock.now = clock.now.plusSeconds(299);
        assertEquals("v1", cache.get(this::load));
        clock.now = clock.now.plusSeconds(1);
        assertEquals("v2", cache.get(this::load));
        assertEquals(2, loads.get());
    }

    @Test
    void invalidateForcesTheNextReadToLoad() {
        cache.get(this::load);
        cache.invalidate();
        assertEquals("v2", cache.get(this::load));
    }

    @Test
    void aLoadThatOverlapsAnInvalidateIsReturnedButNotStored() {
        assertEquals("stale", cache.get(() -> { cache.invalidate(); return "stale"; }));
        assertEquals("v1", cache.get(this::load));
        assertEquals("v1", cache.get(this::load));
    }

    @Test
    void aFailedLoadStoresNothing() {
        assertThrows(IllegalStateException.class, () -> cache.get(() -> { throw new IllegalStateException(); }));
        assertEquals("v1", cache.get(this::load));
    }

    @Test
    void simultaneousMissesShareOneLoad() throws Exception {
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        try (java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Future<String> first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                return load();
            }));
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.Future<String> second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100); // second is now waiting on the first load
            release.countDown();
            assertEquals("v1", first.get(5, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("v1", second.get(5, java.util.concurrent.TimeUnit.SECONDS));
        }
        assertEquals(1, loads.get());
    }

    @Test
    void aWaiterGetsTheSameFailureAndNothingIsStored() throws Exception {
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        try (java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Future<String> first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                throw new IllegalArgumentException("down");
            }));
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.Future<String> second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100);
            release.countDown();
            java.util.concurrent.ExecutionException firstFailure = assertThrows(java.util.concurrent.ExecutionException.class, () -> first.get(5, java.util.concurrent.TimeUnit.SECONDS));
            java.util.concurrent.ExecutionException secondFailure = assertThrows(java.util.concurrent.ExecutionException.class, () -> second.get(5, java.util.concurrent.TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, firstFailure.getCause());
            assertInstanceOf(IllegalArgumentException.class, secondFailure.getCause());
        }
        assertEquals(0, loads.get());
        assertEquals("v1", cache.get(this::load));
    }

    @Test
    void zeroTtlDisablesCaching() {
        com.burapa.guildseedfinder.common.cache.TtlCache<String> disabled = new TtlCache<String>(Duration.ZERO, clock);
        disabled.get(this::load);
        disabled.get(this::load);
        assertEquals(2, loads.get());
    }

    @Test
    void eachChangeClearsOnlyTheListsItAffects() {
        com.burapa.guildseedfinder.common.cache.ReadCaches caches = new ReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger[] counts = new AtomicInteger[ReadCaches.Key.values().length];
        for (int i = 0; i < counts.length; i++) counts[i] = new AtomicInteger();
        Runnable readAll = () -> {
            for (com.burapa.guildseedfinder.common.cache.ReadCaches.Key key : ReadCaches.Key.values())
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

    @Test
    void partsOfOneKeyAreCachedSeparatelyAndClearedTogether() {
        com.burapa.guildseedfinder.common.cache.ReadCaches caches = new ReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger loads = new AtomicInteger();
        caches.get(ReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ReadCaches.Key.PERFORMANCE, "b", loads::incrementAndGet);
        assertEquals(2, loads.get());
        caches.performanceChanged();
        caches.get(ReadCaches.Key.PERFORMANCE, "a", loads::incrementAndGet);
        caches.get(ReadCaches.Key.PERFORMANCE, "b", loads::incrementAndGet);
        assertEquals(4, loads.get());
    }

    @Test
    void tooManyPartsResetTheKeyInsteadOfGrowingWithoutLimit() {
        com.burapa.guildseedfinder.common.cache.ReadCaches caches = new ReadCaches(Duration.ofMinutes(5), clock);
        AtomicInteger loads = new AtomicInteger();
        for (int i = 0; i < ReadCaches.MAX_PARTS; i++) caches.get(ReadCaches.Key.PERFORMANCE, i, loads::incrementAndGet);
        caches.get(ReadCaches.Key.PERFORMANCE, 0, loads::incrementAndGet);
        assertEquals(ReadCaches.MAX_PARTS, loads.get()); // still cached below the limit
        caches.get(ReadCaches.Key.PERFORMANCE, "one-more", loads::incrementAndGet);
        caches.get(ReadCaches.Key.PERFORMANCE, 0, loads::incrementAndGet);
        assertEquals(ReadCaches.MAX_PARTS + 2, loads.get()); // the reset dropped part 0
    }

    private static int[] values(AtomicInteger[] counts) {
        int[] result = new int[counts.length];
        for (int i = 0; i < counts.length; i++) result[i] = counts[i].get();
        return result;
    }
}
