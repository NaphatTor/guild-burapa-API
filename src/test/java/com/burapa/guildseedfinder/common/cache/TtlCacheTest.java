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
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                return load();
            }));
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            var second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100); // second is now waiting on the first load
            release.countDown();
            assertEquals("v1", first.get(5, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals("v1", second.get(5, java.util.concurrent.TimeUnit.SECONDS));
        }
        assertEquals(1, loads.get());
    }

    @Test
    void aWaiterGetsTheSameFailureAndNothingIsStored() throws Exception {
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> cache.get(() -> {
                entered.countDown();
                try { release.await(5, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e) { throw new IllegalStateException(e); }
                throw new IllegalArgumentException("down");
            }));
            assertTrue(entered.await(5, java.util.concurrent.TimeUnit.SECONDS));
            var second = pool.submit(() -> cache.get(this::load));
            Thread.sleep(100);
            release.countDown();
            var firstFailure = assertThrows(java.util.concurrent.ExecutionException.class, () -> first.get(5, java.util.concurrent.TimeUnit.SECONDS));
            var secondFailure = assertThrows(java.util.concurrent.ExecutionException.class, () -> second.get(5, java.util.concurrent.TimeUnit.SECONDS));
            assertInstanceOf(IllegalArgumentException.class, firstFailure.getCause());
            assertInstanceOf(IllegalArgumentException.class, secondFailure.getCause());
        }
        assertEquals(0, loads.get());
        assertEquals("v1", cache.get(this::load));
    }

    @Test
    void zeroTtlDisablesCaching() {
        var disabled = new TtlCache<String>(Duration.ZERO, clock);
        disabled.get(this::load);
        disabled.get(this::load);
        assertEquals(2, loads.get());
    }

    @Test
    void eachChangeClearsOnlyTheListsItAffects() {
        var caches = new ReadCaches(Duration.ofMinutes(5), clock);
        var counts = new AtomicInteger[] { new AtomicInteger(), new AtomicInteger(), new AtomicInteger() };
        Runnable readAll = () -> {
            for (var key : ReadCaches.Key.values())
                caches.get(key, () -> counts[key.ordinal()].incrementAndGet());
        };
        readAll.run();
        caches.seedsChanged(); readAll.run();
        assertArrayEquals(new int[] { 1, 1, 2 }, values(counts));
        caches.flowersChanged(); readAll.run();
        assertArrayEquals(new int[] { 2, 1, 3 }, values(counts));
        caches.membersChanged(); readAll.run();
        assertArrayEquals(new int[] { 2, 2, 4 }, values(counts));
    }

    private static int[] values(AtomicInteger[] counts) {
        var result = new int[counts.length];
        for (int i = 0; i < counts.length; i++) result[i] = counts[i].get();
        return result;
    }
}
