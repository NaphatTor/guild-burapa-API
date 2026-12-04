package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.SaveSeedsRequest;
import com.burapa.guildseedfinder.member.Model.SeedInventory;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.firebase.DocumentIds;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.HashSet;

@Service
public class SeedService {
    private final SeedDao seeds;
    private final ReadCaches caches;

    /**
     * สร้าง service โดยรับ SeedDao เข้ามาใช้
     *
     * @param seeds ตัวช่วย SeedDao ที่เมธอดนี้เรียกใช้
     */
    public SeedService(SeedDao seeds) { this(seeds, ReadCaches.disabled()); }

    /**
     * ตัวที่ Spring ใช้: ล้าง cache ภาพรวมคลังทุกครั้งที่บันทึก
     *
     * @param seeds ตัวช่วย SeedDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public SeedService(SeedDao seeds, ReadCaches caches) { this.seeds = seeds; this.caches = caches; }

    /**
     * โหลดเมล็ดพันธุ์ของสมาชิก หลังตรวจรูปแบบ memberId
     *
     * @param memberId รหัสสมาชิก
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    public SeedInventory load(String memberId) {
        validateMemberId(memberId);
        return seeds.load(memberId);
    }

    /**
     * บันทึกเมล็ดพันธุ์ หลังตรวจสิทธิ์ (ADMIN หรือเจ้าของเอง) และตรวจข้อมูลที่ส่งมา
     *
     * @param memberId รหัสสมาชิก
     * @param request รายการรหัสดอกไม้ (flowerIds) และเลขเวอร์ชันก่อนบันทึก (expectedVersion)
     * @param user โปรไฟล์บัญชี ที่ส่งเข้าเมธอด
     * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
     */
    public SeedInventory save(String memberId, SaveSeedsRequest request, UserProfile user) {
        validateMemberId(memberId);
        if (user.role() != UserRole.ADMIN && !memberId.equals(user.memberId()))
            throw new AccessDeniedException("Cannot edit another member's seeds.");
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0
                || request.flowerIds() == null || request.flowerIds().size() > 400)
            throw new InvalidRequestException();
        HashSet<String> unique = new HashSet<String>();
        for (String flowerId : request.flowerIds()) {
            if (!DocumentIds.isFlowerId(flowerId) || !unique.add(flowerId))
                throw new InvalidRequestException();
        }
        try {
            return seeds.save(memberId, request.expectedVersion(), request.flowerIds());
        } finally {
            caches.seedsChanged(); // ล้างแม้ล้มเหลว เพราะ timeout อาจเกิดหลัง commit แล้ว
        }
    }

    /**
     * ตรวจรูปแบบ memberId ถ้าไม่ถูกต้องโยน InvalidRequestException
     *
     * @param memberId รหัสสมาชิก
     */
    private static void validateMemberId(String memberId) {
        if (!DocumentIds.isMemberId(memberId)) throw new InvalidRequestException();
    }
}
