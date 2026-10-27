package com.burapa.guildseedfinder.member;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.util.HashSet;

@Service
public class SeedService {
    private final SeedDao seeds;

    public SeedService(SeedDao seeds) { this.seeds = seeds; }

    public SeedInventory load(String memberId) {
        validateMemberId(memberId);
        return seeds.load(memberId);
    }

    public SeedInventory save(String memberId, SaveSeedsRequest request, UserProfile user) {
        validateMemberId(memberId);
        if (user.role() != UserRole.ADMIN && !memberId.equals(user.memberId()))
            throw new AccessDeniedException("Cannot edit another member's seeds.");
        if (request == null || request.expectedVersion() == null || request.expectedVersion() < 0
                || request.flowerIds() == null || request.flowerIds().size() > 400)
            throw new InvalidRequestException();
        var unique = new HashSet<String>();
        for (String flowerId : request.flowerIds()) {
            if (flowerId == null || !flowerId.matches("[A-Za-z0-9_-]{1,1500}") || !unique.add(flowerId))
                throw new InvalidRequestException();
        }
        return seeds.save(memberId, request.expectedVersion(), request.flowerIds());
    }

    private static void validateMemberId(String memberId) {
        if (memberId == null || !memberId.matches("[A-Za-z0-9._-]{1,1500}"))
            throw new InvalidRequestException();
    }
}
