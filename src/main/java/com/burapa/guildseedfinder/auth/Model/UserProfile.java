package com.burapa.guildseedfinder.auth.Model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.security.Principal;

public record UserProfile(String uid, String username, UserRole role, String memberId, boolean active)
        implements Principal {
    /**
     * คืน uid เป็นชื่อของ Principal (ไม่ใส่ใน JSON)
     *
     * @return ข้อความ
     */
    @Override
    @JsonIgnore
    public String getName() { return uid; }
}
