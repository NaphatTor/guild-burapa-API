package com.burapa.guildseedfinder.member;

import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

@Service
public class MemberService {
    private final MemberDao members;

    public MemberService(MemberDao members) { this.members = members; }

    public List<MemberSummary> listActive() {
        return members.listActive().stream()
                .sorted(Comparator.comparing(MemberSummary::gameName).thenComparing(MemberSummary::memberId))
                .toList();
    }
}
