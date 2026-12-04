package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;
import com.google.firebase.auth.AuthErrorCode;

@Component
public class FirebaseIdTokenVerifier implements IdTokenVerifier {
    private final FirebaseAuth firebaseAuth;

    /**
     * รับ FirebaseAuth ที่ใช้ตรวจ token
     *
     * @param firebaseAuth ตัวเชื่อมต่อบริการ Firebase Authentication ที่ส่งเข้าเมธอด
     */
    public FirebaseIdTokenVerifier(FirebaseAuth firebaseAuth) { this.firebaseAuth = firebaseAuth; }

    /**
     * ตรวจ ID token แล้วคืน uid ถ้า token ไม่ถูกต้องโยน BadCredentials เหตุอื่นโยน DataUnavailable
     *
     * @param token ค่า token ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    @Override
    public String verifyUid(String token) {
        try {
            return firebaseAuth.verifyIdToken(token).getUid();
        } catch (FirebaseAuthException exception) {
            // Firebase Admin 9.11.0: only identity rejection is a client authentication failure.
            // Certificate fetching, configuration and unclassified SDK failures fail closed as 503.
            AuthErrorCode code = exception.getAuthErrorCode();
            if (code != null) {
                switch (code) {
                    case INVALID_ID_TOKEN, EXPIRED_ID_TOKEN, REVOKED_ID_TOKEN,
                            USER_DISABLED, USER_NOT_FOUND, TENANT_ID_MISMATCH ->
                            throw new BadCredentialsException("Firebase ID token is invalid or expired.");
                    default -> { }
                }
            }
            // Do not retain SDK messages or causes containing dependency/request details.
            throw new DataUnavailableException();
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Firebase ID token is invalid or expired.");
        }
    }
}
