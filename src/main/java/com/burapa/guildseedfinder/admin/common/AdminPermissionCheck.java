package com.burapa.guildseedfinder.admin.common;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import org.springframework.security.access.AccessDeniedException;

public final class AdminPermissionCheck {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminPermissionCheck() {}

    /**
     * ตรวจว่าผู้ใช้เป็น ADMIN ที่ยัง active ถ้าไม่ใช่โยน AccessDeniedException
     *
     * @param actor โปรไฟล์ของผู้ใช้ที่สั่งทำรายการ
     */
    public static void require(UserProfile actor) {
        if (actor == null || !actor.active() || actor.role() != UserRole.ADMIN)
            throw new AccessDeniedException("Administrator access is required.");
    }
}
