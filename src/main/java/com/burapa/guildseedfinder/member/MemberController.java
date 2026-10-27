package com.burapa.guildseedfinder.member;

import com.burapa.guildseedfinder.auth.UserProfile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import org.springframework.security.core.Authentication;

@RestController
@RequestMapping("/api/v1/members")
public class MemberController {
    private final MemberService members;
    private final SeedService seeds;

    public MemberController(MemberService members, SeedService seeds) { this.members = members; this.seeds = seeds; }

    @GetMapping
    public List<MemberSummary> list() { return members.listActive(); }

    @GetMapping("/{memberId}/seeds")
    public SeedInventory seeds(@PathVariable String memberId) { return seeds.load(memberId); }

    @PutMapping("/{memberId}/seeds")
    public SeedInventory saveSeeds(@PathVariable String memberId, @RequestBody SaveSeedsRequest request,
                                   Authentication authentication) {
        return seeds.save(memberId, request, (UserProfile) authentication.getPrincipal());
    }
}
