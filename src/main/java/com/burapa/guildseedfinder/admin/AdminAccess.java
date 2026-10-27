package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import org.springframework.security.access.AccessDeniedException;

final class AdminAccess {
    private AdminAccess() {}

    static void require(UserProfile actor) {
        if (actor == null || !actor.active() || actor.role() != UserRole.ADMIN)
            throw new AccessDeniedException("Administrator access is required.");
    }
}
