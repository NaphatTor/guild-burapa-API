package com.burapa.guildseedfinder.admin.member.service;

import com.burapa.guildseedfinder.admin.common.AdminRequests;
import com.burapa.guildseedfinder.admin.common.AdminFirestore;
import com.burapa.guildseedfinder.admin.common.AdminAccess;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminMemberService {
    private final AdminMemberDao members;
    private final ReadCaches caches;

    /**
     * รับ DAO ของสมาชิก
     *
     * @param members ตัวช่วย AdminMemberDao ที่เมธอดนี้เรียกใช้
     */
    public AdminMemberService(AdminMemberDao members) { this(members, ReadCaches.disabled()); }

    /**
     * ตัวที่ Spring ใช้: ล้าง cache รายชื่อสมาชิกทุกครั้งที่เขียน
     *
     * @param members ตัวช่วย AdminMemberDao ที่เมธอดนี้เรียกใช้
     * @param caches ตัวช่วย ReadCaches ที่เมธอดนี้เรียกใช้
     */
    @Autowired
    public AdminMemberService(AdminMemberDao members, ReadCaches caches) { this.members = members; this.caches = caches; }

    /**
     * สร้างสมาชิกใหม่ (เฉพาะ ADMIN)
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ข้อมูลสรุปของสมาชิก
     */
    public MemberSummary create(UserProfile actor, Map<String, Object> body) {
        AdminAccess.require(actor);
        AdminRequests.MemberCreate request = AdminRequests.memberCreate(body);
        try {
            return members.create(request);
        } finally {
            caches.membersChanged();
        }
    }

    /**
     * แก้ไขข้อมูลสมาชิกตาม memberId (เฉพาะ ADMIN)
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     * @param memberId รหัสสมาชิก
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ข้อมูลสรุปของสมาชิก
     */
    public MemberSummary patch(UserProfile actor, String memberId, Map<String, Object> body) {
        AdminAccess.require(actor);
        String id = AdminRequests.memberId(memberId);
        AdminRequests.MemberPatch patch = AdminRequests.memberPatch(body);
        try {
            return members.patch(id, patch);
        } finally {
            caches.membersChanged();
        }
    }
}
