package com.burapa.guildseedfinder.common.security;

import org.springframework.security.core.AuthenticationException;

public interface IdTokenVerifier {
    String verifyUid(String token) throws AuthenticationException;
}
