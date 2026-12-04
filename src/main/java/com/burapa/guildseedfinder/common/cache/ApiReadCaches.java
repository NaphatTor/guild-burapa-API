package com.burapa.guildseedfinder.common.cache;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/**
 * cache ของรายการที่ทุกหน้าโหลดซ้ำบ่อย (ดอกไม้ สมาชิก ภาพรวมคลังของกิลด์ และผลงานของกิลด์)
 * server บน Render รันตัวเดียว จึงเก็บในหน่วยความจำได้ ค่าจะหายเองเมื่อ server หลับ
 * ทุกการเขียนที่เปลี่ยนข้อมูลเหล่านี้ต้องเรียกเมธอด ...Changed() ที่ตรงกัน
 * ผลที่จำไว้เป็นชุดเดียวกันสำหรับทุกผู้ใช้ ห้ามใช้กับ endpoint ที่กรองข้อมูลตามผู้ใช้ (ApiReadCachesContractTest ตรึงไว้)
 */
@Component
public class ApiReadCaches {
    public enum Key { FLOWERS, MEMBERS, INVENTORY, PERFORMANCE }

    /** จำนวนชุดย่อยสูงสุดต่อ key กันหน่วยความจำโตจาก parameter ที่ไม่ซ้ำกัน (เกินแล้วล้างทั้ง key) */
    static final int MAX_PARTS = 512;

    private final Duration ttl;
    private final Clock clock;
    private final Map<Key, ConcurrentMap<Object, TtlCache<Object>>> caches = new EnumMap<>(Key.class);

    /**
     * อ่านเวลาเก็บจาก app.read-cache.ttl (ค่าเริ่มต้น 5 นาที, PT0S = ปิด)
     *
     * @param ttl ค่า ttl ชนิด Duration ที่เมธอดรับมา
     */
    @Autowired
    public ApiReadCaches(@Value("${app.read-cache.ttl:PT5M}") Duration ttl) { this(ttl, Clock.systemUTC()); }

    /**
     * สร้าง ApiReadCaches และเตรียมค่าที่คลาสนี้ใช้
     *
     * @param ttl ค่า ttl ชนิด Duration ที่เมธอดรับมา
     * @param clock ตัวช่วย Clock ที่เมธอดนี้เรียกใช้
     */
    public ApiReadCaches(Duration ttl, Clock clock) {
        this.ttl = ttl;
        this.clock = clock;
        for (Key key : Key.values()) caches.put(key, new ConcurrentHashMap<>());
    }

    /**
     * cache ที่ปิดไว้ ใช้กับโค้ดที่สร้าง service เองโดยไม่ผ่าน Spring (เช่นเทสต์)
     *
     * @return ค่าชนิด ApiReadCaches
     */
    public static ApiReadCaches disabled() { return new ApiReadCaches(Duration.ZERO, Clock.systemUTC()); }

    /**
     * ผลชุดเดียวของ key นั้น (รายการที่ไม่มี parameter)
     *
     * @param key ค่า key ชนิด Key ที่เมธอดรับมา
     * @param loader ค่า loader ชนิด {@code Supplier<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    public <T> T get(Key key, Supplier<T> loader) { return get(key, "", loader); }

    /**
     * ผลแยกตาม part ของ key เดียวกัน เช่น PERFORMANCE แยกตามจำนวนรอบหรือ memberId
     * part ต้องไม่ขึ้นกับผู้ใช้ที่เรียก เพราะผลชุดเดียวกันถูกส่งให้ทุกคน
     * @param key ค่า key ชนิด Key ที่เมธอดรับมา
     * @param part ค่า part ชนิด Object ที่เมธอดรับมา
     * @param loader ค่า loader ชนิด {@code Supplier<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    @SuppressWarnings("unchecked")
    public <T> T get(Key key, Object part, Supplier<T> loader) {
        ConcurrentMap<Object,TtlCache<Object>> parts = caches.get(key);
        if (parts.size() >= MAX_PARTS && !parts.containsKey(part)) parts.clear();
        TtlCache<Object> cache = parts.computeIfAbsent(part, ignored -> new TtlCache<>(ttl, clock));
        return (T) cache.get((Supplier<Object>) (Supplier<?>) loader);
    }

    /** เพิ่ม เปิดใช้ หรือแก้ดอกไม้ */
    public void flowersChanged() { invalidate(Key.FLOWERS, Key.INVENTORY); }

    /** เพิ่มหรือแก้สมาชิก (รวมเปิด/ปิดใช้งาน) ผลงานของกิลด์แสดงเฉพาะสมาชิกที่ active จึงล้างด้วย */
    public void membersChanged() { invalidate(Key.MEMBERS, Key.INVENTORY, Key.PERFORMANCE); }

    /** บันทึกคลังดอกไม้ของสมาชิก ล้าง MEMBERS ด้วยเพราะ MemberSummary มี seedVersion */
    public void seedsChanged() { invalidate(Key.MEMBERS, Key.INVENTORY); }

    /** ADMIN เขียนรอบแข่ง คะแนน ยอดบริจาค หรือเกณฑ์ผ่าน */
    public void performanceChanged() { invalidate(Key.PERFORMANCE); }

    /**
     * ล้างทุกชุดย่อยของ key: ให้ load ที่ค้างอยู่ไม่ถูกเก็บ แล้วทิ้งชุดย่อยทั้งหมด
     *
     * @param keys ค่า keys ชนิด Key[] ที่เมธอดรับมา
     */
    private void invalidate(Key... keys) {
        for (Key key : keys) {
            ConcurrentMap<Object,TtlCache<Object>> parts = caches.get(key);
            parts.values().forEach(TtlCache::invalidate);
            parts.clear();
        }
    }
}
