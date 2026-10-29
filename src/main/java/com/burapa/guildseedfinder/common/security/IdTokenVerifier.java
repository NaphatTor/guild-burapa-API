package com.burapa.guildseedfinder.common.security;

import org.springframework.security.core.AuthenticationException;

public interface IdTokenVerifier {
    /** ตรวจ token แล้วคืน uid ของเจ้าของ token */
    String verifyUid(String token) throws AuthenticationException;
}
