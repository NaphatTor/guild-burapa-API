package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.member.MemberSummary;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class AdminMemberService {
    private final AdminMemberDao members;

    public AdminMemberService(AdminMemberDao members) { this.members = members; }

    public MemberSummary create(UserProfile actor, Map<String, Object> body) {
        AdminAccess.require(actor);
        return members.create(AdminRequests.memberCreate(body));
    }

    public MemberSummary patch(UserProfile actor, String memberId, Map<String, Object> body) {
        AdminAccess.require(actor);
        return members.patch(AdminRequests.memberId(memberId), AdminRequests.memberPatch(body));
    }
}
