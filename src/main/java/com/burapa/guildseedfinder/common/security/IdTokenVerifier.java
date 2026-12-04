package com.burapa.guildseedfinder.common.security;

import org.springframework.security.core.AuthenticationException;

public interface IdTokenVerifier {
    /**
     * ตรวจ token แล้วคืน uid ของเจ้าของ token
     *
     * @param token ค่า token ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    String verifyUid(String token) throws AuthenticationException;
}
