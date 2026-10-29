package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.common.cache.ReadCaches;
import com.burapa.guildseedfinder.member.MemberSummary;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminMemberService {
    private final AdminMemberDao members;
    private final ReadCaches caches;

    /** รับ DAO ของสมาชิก */
    public AdminMemberService(AdminMemberDao members) { this(members, ReadCaches.disabled()); }

    /** ตัวที่ Spring ใช้: ล้าง cache รายชื่อสมาชิกทุกครั้งที่เขียน */
    @Autowired
    public AdminMemberService(AdminMemberDao members, ReadCaches caches) { this.members = members; this.caches = caches; }

    /** สร้างสมาชิกใหม่ (เฉพาะ ADMIN) */
    public MemberSummary create(UserProfile actor, Map<String, Object> body) {
        AdminAccess.require(actor);
        var request = AdminRequests.memberCreate(body);
        try {
            return members.create(request);
        } finally {
            caches.membersChanged();
        }
    }

    /** แก้ไขข้อมูลสมาชิกตาม memberId (เฉพาะ ADMIN) */
    public MemberSummary patch(UserProfile actor, String memberId, Map<String, Object> body) {
        AdminAccess.require(actor);
        String id = AdminRequests.memberId(memberId);
        var patch = AdminRequests.memberPatch(body);
        try {
            return members.patch(id, patch);
        } finally {
            caches.membersChanged();
        }
    }
}
