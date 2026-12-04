package com.burapa.guildseedfinder.common.cache;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;

/**
 * จำผลอ่านล่าสุดไว้ในหน่วยความจำตามเวลาที่กำหนด เพื่อไม่ต้องอ่าน Firestore ซ้ำทุกครั้งที่มีคนเปิดหน้า
 * ถ้าถูกล้าง (invalidate) ระหว่างที่กำลังโหลด ผลของการโหลดนั้นจะไม่ถูกเก็บ เพราะอาจเป็นข้อมูลก่อนการบันทึก
 * ถ้า loader โยน exception จะไม่มีอะไรถูกเก็บ และคำขอที่รอผลเดียวกันจะได้ exception นั้นด้วย
 */
public final class TtlCache<T> {
    private final Duration ttl;
    private final Clock clock;
    private T value;
    private Instant expiresAt = Instant.MIN;
    private long generation;
    private CompletableFuture<T> inFlight;
    private long inFlightGeneration;

    /**
     * ttl เป็น 0 หรือติดลบ = ปิด cache (โหลดใหม่ทุกครั้ง)
     *
     * @param ttl ค่า ttl ชนิด Duration ที่เมธอดรับมา
     * @param clock ตัวช่วย Clock ที่เมธอดนี้เรียกใช้
     */
    public TtlCache(Duration ttl, Clock clock) {
        this.ttl = ttl == null ? Duration.ZERO : ttl;
        this.clock = clock;
    }

    /**
     * คืนค่าที่จำไว้ถ้ายังไม่หมดอายุ ไม่งั้นเรียก loader แล้วจำผลไว้
     * ถ้ามีหลายคำขอเข้ามาพร้อมกันตอนที่ยังไม่มีค่า จะโหลดแค่ครั้งเดียวแล้วแบ่งผลกัน (เช่นตอน server เพิ่งตื่น)
     * @param loader ค่า loader ชนิด {@code Supplier<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    public T get(Supplier<T> loader) {
        CompletableFuture<T> flight;
        boolean owner = false;
        long started;
        synchronized (this) {
            if (value != null && clock.instant().isBefore(expiresAt)) return value;
            if (inFlight != null && inFlightGeneration == generation) {
                flight = inFlight;
            } else {
                flight = new CompletableFuture<>();
                inFlight = flight;
                inFlightGeneration = generation;
                owner = true;
            }
            started = generation;
        }
        if (!owner) return join(flight);
        try {
            T loaded = loader.get();
            synchronized (this) {
                if (loaded != null && generation == started && enabled()) {
                    value = loaded;
                    expiresAt = clock.instant().plus(ttl);
                }
                if (inFlight == flight) inFlight = null;
            }
            flight.complete(loaded);
            return loaded;
        } catch (RuntimeException | Error failure) {
            synchronized (this) { if (inFlight == flight) inFlight = null; }
            flight.completeExceptionally(failure);
            throw failure;
        }
    }

    /** ล้างค่าที่จำไว้ การโหลดที่เริ่มก่อนหน้านี้จะไม่ถูกเก็บ */
    public synchronized void invalidate() {
        generation++;
        inFlight = null;
        value = null;
        expiresAt = Instant.MIN;
    }

    /**
     * รอผลของการโหลดที่กำลังทำอยู่ ถ้าล้มเหลวจะโยน exception ตัวเดียวกับที่ผู้โหลดได้รับ
     *
     * @param flight ค่า flight ชนิด {@code CompletableFuture<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    private static <T> T join(CompletableFuture<T> flight) {
        try {
            return flight.join();
        } catch (CompletionException wrapped) {
            if (wrapped.getCause() instanceof RuntimeException runtime) throw runtime;
            if (wrapped.getCause() instanceof Error error) throw error;
            throw wrapped;
        }
    }

    /**
     * ตรวจว่าเปิดใช้แคชตามระยะเวลาที่ตั้งไว้หรือไม่
     *
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private boolean enabled() { return !ttl.isZero() && !ttl.isNegative(); }
}
