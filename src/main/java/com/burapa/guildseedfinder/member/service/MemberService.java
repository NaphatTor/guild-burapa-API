package com.burapa.guildseedfinder.member.service;

import com.burapa.guildseedfinder.member.Model.MemberSummary;

import com.burapa.guildseedfinder.common.cache.ApiReadCaches;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class MemberService {
    private final MemberDao members;
    private final ApiReadCaches caches;

    /**
     * สร้าง service โดยรับ MemberDao เข้ามาใช้
     *
     * @param members ตัวช่วย MemberDao ที่เมธอดนี้เรียกใช้
     */
    public MemberService(MemberDao members) { this(members, ApiReadCaches.disabled()); }

    /**
     * ตัวที่ Spring ใช้: รายชื่อสมาชิกถูกจำไว้ใน ApiReadCaches และล้างเมื่อแอดมินเพิ่มหรือแก้สมาชิก
     *
     * @param members ตัวช่วย MemberDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ApiReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public MemberService(MemberDao members, ApiReadCaches caches) { this.members = members; this.caches = caches; }

    /**
     * ดึงสมาชิกที่ active เรียงตาม gameName แล้ว memberId
     *
     * @return รายการข้อมูลสรุปของสมาชิก
     */
    public List<MemberSummary> listActive() {
        return caches.get(ApiReadCaches.Key.MEMBERS, () -> members.listActive().stream()
                .sorted(Comparator.comparing(MemberSummary::gameName).thenComparing(MemberSummary::memberId))
                .toList());
    }
}
