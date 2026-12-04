package com.burapa.guildseedfinder.flower.service;

import com.burapa.guildseedfinder.flower.Model.FlowerName;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;

import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class FlowerService {
    private final FlowerDao flowers;
    private final ApiReadCaches caches;

    /**
     * สร้าง service โดยรับ FlowerDao เข้ามาใช้
     *
     * @param flowers ตัวช่วย FlowerDao ที่เมธอดนี้เรียกใช้
     */
    public FlowerService(FlowerDao flowers) { this(flowers, ApiReadCaches.disabled()); }

    /**
     * ตัวที่ Spring ใช้: รายการดอกไม้ถูกจำไว้ใน ApiReadCaches และล้างเมื่อเพิ่มหรือเปิดใช้ดอกไม้
     *
     * @param flowers ตัวช่วย FlowerDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ApiReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public FlowerService(FlowerDao flowers, ApiReadCaches caches) { this.flowers = flowers; this.caches = caches; }

    /**
     * ดึงดอกไม้ที่ active เรียงตามชื่อแล้วตาม flowerId
     *
     * @return รายการข้อมูลสรุปดอกไม้
     */
    public List<FlowerSummary> listActive() {
        return caches.get(ApiReadCaches.Key.FLOWERS, () -> flowers.listActive().stream()
                .sorted(Comparator.comparing(FlowerSummary::name).thenComparing(FlowerSummary::flowerId))
                .toList());
    }

    /**
     * ดึงดอกไม้ทุกชนิดรวมที่ปิดใช้งาน (เรียงแบบเดียวกัน) ให้หน้าเลือกเมล็ดแสดงชื่อดอกไม้ที่ถืออยู่ก่อนถูกปิด
     *
     * @return รายการข้อมูลสรุปดอกไม้
     */
    public List<FlowerSummary> listAll() {
        return caches.get(ApiReadCaches.Key.FLOWERS, "all", () -> flowers.listAll().stream()
                .sorted(Comparator.comparing(FlowerSummary::name).thenComparing(FlowerSummary::flowerId))
                .toList());
    }

    /**
     * ตรวจและ normalize ชื่อ แล้วสร้างดอกไม้ใหม่ผ่าน DAO
     *
     * @param rawName ค่า rawName ชนิด String ที่เมธอดรับมา
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ข้อมูลสรุปดอกไม้
     */
    public FlowerSummary create(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = FlowerName.display(rawName);
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        try {
            return flowers.create(name, normalized, FlowerName.id(normalized), uid);
        } finally {
            caches.flowersChanged(); // ล้างแม้ล้มเหลว เพราะ timeout อาจเกิดหลังเขียนสำเร็จแล้ว
        }
    }

    /**
     * ADMIN-only path (enforced by the controller): re-enable a flower an administrator previously deactivated.
     *
     * @param rawName ค่า rawName ชนิด String ที่เมธอดรับมา
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ข้อมูลสรุปดอกไม้ ถ้าพบ หรือ Optional ว่าง
     */
    public Optional<FlowerSummary> reactivateInactive(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = FlowerName.display(rawName);
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        try {
            return flowers.reactivateInactive(name, normalized, FlowerName.id(normalized));
        } finally {
            caches.flowersChanged();
        }
    }
}
