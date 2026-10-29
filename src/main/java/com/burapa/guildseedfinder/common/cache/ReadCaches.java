package com.burapa.guildseedfinder.common.cache;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * cache ของรายการที่ทุกหน้าโหลดซ้ำบ่อย (ดอกไม้ สมาชิก และภาพรวมคลังของกิลด์)
 * server บน Render รันตัวเดียว จึงเก็บในหน่วยความจำได้ ค่าจะหายเองเมื่อ server หลับ
 * ทุกการเขียนที่เปลี่ยนข้อมูลเหล่านี้ต้องเรียกเมธอด ...Changed() ที่ตรงกัน
 * ผลที่จำไว้เป็นชุดเดียวกันสำหรับทุกผู้ใช้ ห้ามใช้กับ endpoint ที่กรองข้อมูลตามผู้ใช้ (ReadCachesContractTest ตรึงไว้)
 */
@Component
public class ReadCaches {
    public enum Key { FLOWERS, MEMBERS, INVENTORY }

    private final Map<Key, TtlCache<Object>> caches = new EnumMap<>(Key.class);

    /** อ่านเวลาเก็บจาก app.read-cache.ttl (ค่าเริ่มต้น 5 นาที, PT0S = ปิด) */
    @Autowired
    public ReadCaches(@Value("${app.read-cache.ttl:PT5M}") Duration ttl) { this(ttl, Clock.systemUTC()); }

    public ReadCaches(Duration ttl, Clock clock) {
        for (Key key : Key.values()) caches.put(key, new TtlCache<>(ttl, clock));
    }

    /** cache ที่ปิดไว้ ใช้กับโค้ดที่สร้าง service เองโดยไม่ผ่าน Spring (เช่นเทสต์) */
    public static ReadCaches disabled() { return new ReadCaches(Duration.ZERO, Clock.systemUTC()); }

    @SuppressWarnings("unchecked")
    public <T> T get(Key key, Supplier<T> loader) {
        return (T) caches.get(key).get((Supplier<Object>) (Supplier<?>) loader);
    }

    /** เพิ่ม เปิดใช้ หรือแก้ดอกไม้ */
    public void flowersChanged() { invalidate(Key.FLOWERS, Key.INVENTORY); }

    /** เพิ่มหรือแก้สมาชิก (รวมเปิด/ปิดใช้งาน) */
    public void membersChanged() { invalidate(Key.MEMBERS, Key.INVENTORY); }

    /** บันทึกคลังดอกไม้ของสมาชิก */
    public void seedsChanged() { invalidate(Key.INVENTORY); }

    private void invalidate(Key... keys) { for (Key key : keys) caches.get(key).invalidate(); }
}
