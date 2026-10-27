package com.burapa.guildseedfinder.common.security;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

@Component
public class FirebaseIdTokenVerifier implements IdTokenVerifier {
    private final FirebaseAuth firebaseAuth;

    public FirebaseIdTokenVerifier(FirebaseAuth firebaseAuth) { this.firebaseAuth = firebaseAuth; }

    @Override
    public String verifyUid(String token) {
        try {
            return firebaseAuth.verifyIdToken(token).getUid();
        } catch (FirebaseAuthException | IllegalArgumentException exception) {
            throw new BadCredentialsException("Firebase ID token is invalid or expired.");
        }
    }
}
