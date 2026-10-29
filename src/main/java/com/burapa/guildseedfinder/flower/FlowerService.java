package com.burapa.guildseedfinder.flower;

import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class FlowerService {
    private final FlowerDao flowers;
    private final ReadCaches caches;

    /** สร้าง service โดยรับ FlowerDao เข้ามาใช้ */
    public FlowerService(FlowerDao flowers) { this(flowers, ReadCaches.disabled()); }

    /** ตัวที่ Spring ใช้: รายการดอกไม้ถูกจำไว้ใน ReadCaches และล้างเมื่อเพิ่มหรือเปิดใช้ดอกไม้ */
    @Autowired
    public FlowerService(FlowerDao flowers, ReadCaches caches) { this.flowers = flowers; this.caches = caches; }

    /** ดึงดอกไม้ที่ active เรียงตามชื่อแล้วตาม flowerId */
    public List<FlowerSummary> listActive() {
        return caches.get(ReadCaches.Key.FLOWERS, () -> flowers.listActive().stream()
                .sorted(Comparator.comparing(FlowerSummary::name).thenComparing(FlowerSummary::flowerId))
                .toList());
    }

    /** ตรวจและ normalize ชื่อ แล้วสร้างดอกไม้ใหม่ผ่าน DAO */
    public FlowerSummary create(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = java.text.Normalizer.normalize(rawName, java.text.Normalizer.Form.NFC)
                .strip().replaceAll("(?U)\\s+", " ");
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        try {
            return flowers.create(name, normalized, FlowerName.id(normalized), uid);
        } finally {
            caches.flowersChanged(); // ล้างแม้ล้มเหลว เพราะ timeout อาจเกิดหลังเขียนสำเร็จแล้ว
        }
    }

    /** ADMIN-only path (enforced by the controller): re-enable a flower an administrator previously deactivated. */
    public Optional<FlowerSummary> reactivateInactive(String rawName, String uid) {
        String normalized = FlowerName.normalize(rawName);
        String name = java.text.Normalizer.normalize(rawName, java.text.Normalizer.Form.NFC)
                .strip().replaceAll("(?U)\\s+", " ");
        if (uid == null || uid.isBlank()) throw new InvalidRequestException();
        try {
            return flowers.reactivateInactive(name, normalized, FlowerName.id(normalized));
        } finally {
            caches.flowersChanged();
        }
    }
}
