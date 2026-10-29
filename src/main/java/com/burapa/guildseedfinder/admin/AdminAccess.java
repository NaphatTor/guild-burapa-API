package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import org.springframework.security.access.AccessDeniedException;

final class AdminAccess {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminAccess() {}

    /** ตรวจว่าผู้ใช้เป็น ADMIN ที่ยัง active ถ้าไม่ใช่โยน AccessDeniedException */
    static void require(UserProfile actor) {
        if (actor == null || !actor.active() || actor.role() != UserRole.ADMIN)
            throw new AccessDeniedException("Administrator access is required.");
    }
}
