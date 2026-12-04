package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.auth.controller.AuthController;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.auth.service.UserProfileResolver;

import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import com.google.firebase.ErrorCode;
import com.google.firebase.auth.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(classes = FirebaseIdTokenVerifierTest.TestApplication.class)
@AutoConfigureMockMvc
class FirebaseIdTokenVerifierTest {
    @Autowired MockMvc mvc;
    @Autowired FirebaseAuth auth;
    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach void resetSdk() { reset(auth); }

    /**
     * ทดสอบกรณี rejectedIdentityIs401
     *
     * @param code ค่า code ชนิด AuthErrorCode ที่เมธอดรับมา
     */
    @ParameterizedTest
    @EnumSource(value = AuthErrorCode.class, names = {"INVALID_ID_TOKEN", "EXPIRED_ID_TOKEN", "REVOKED_ID_TOKEN",
            "USER_DISABLED", "USER_NOT_FOUND", "TENANT_ID_MISMATCH"})
    void rejectedIdentityIs401(AuthErrorCode code) throws Exception {
        when(auth.verifyIdToken("fixture-token")).thenThrow(failure(ErrorCode.UNAUTHENTICATED, code));
        assertFailure(401, "AUTHENTICATION_REQUIRED");
    }

    /**
     * ทดสอบกรณี dependencyFailureIs503
     *
     * @param code ค่า code ชนิด AuthErrorCode ที่เมธอดรับมา
     */
    @ParameterizedTest
    @EnumSource(value = AuthErrorCode.class, names = {"CERTIFICATE_FETCH_FAILED", "CONFIGURATION_NOT_FOUND"})
    void dependencyFailureIs503(AuthErrorCode code) throws Exception {
        when(auth.verifyIdToken("fixture-token")).thenThrow(failure(ErrorCode.INTERNAL, code));
        assertFailure(503, "DATA_UNAVAILABLE");
    }

    /**
     * ทดสอบกรณี unclassifiedSdkFailureFailsClosedAs503
     *
     * @param code ค่า code ชนิด ErrorCode ที่เมธอดรับมา
     */
    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void unclassifiedSdkFailureFailsClosedAs503(ErrorCode code) throws Exception {
        when(auth.verifyIdToken("fixture-token")).thenThrow(failure(code, null));
        assertFailure(503, "DATA_UNAVAILABLE");
    }

    /** ทดสอบกรณี malformedTokenIs401 */
    @Test void malformedTokenIs401() throws Exception {
        when(auth.verifyIdToken("fixture-token")).thenThrow(new IllegalArgumentException("sdk-private-detail"));
        assertFailure(401, "AUTHENTICATION_REQUIRED");
    }

    /** ทดสอบกรณี validTokenUsesVerifiedProfileWithoutRetainingSession */
    @Test void validTokenUsesVerifiedProfileWithoutRetainingSession() throws Exception {
        FirebaseToken token = mock(FirebaseToken.class);
        when(token.getUid()).thenReturn("verified-uid");
        when(auth.verifyIdToken("fixture-token")).thenReturn(token);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer fixture-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uid").value("verified-uid"));
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    /**
     * ส่งผลจาก failure กลับให้ส่วนที่เรียกใช้
     *
     * @param code ค่า code ชนิด ErrorCode ที่เมธอดรับมา
     * @param authCode ค่า authCode ชนิด AuthErrorCode ที่เมธอดรับมา
     * @return ค่าชนิด FirebaseAuthException
     */
    private FirebaseAuthException failure(ErrorCode code, AuthErrorCode authCode) {
        return new FirebaseAuthException(code, "sdk-private-detail", null, null, authCode);
    }
    /**
     * ตรวจยืนยันว่าค่าในส่วน Failure
     *
     * @param expected ค่า expected ชนิด int ที่เมธอดรับมา
     * @param code ค่า code ชนิด String ที่เมธอดรับมา
     */
    private void assertFailure(int expected, String code) throws Exception {
        ResultActions result = mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer fixture-token"))
                .andExpect(status().is(expected)).andExpect(jsonPath("$.error.code").value(code))
                .andExpect(content().string(not(containsString("sdk-private-detail"))))
                .andExpect(content().string(not(containsString("fixture-token"))))
                .andExpect(header().doesNotExist("Set-Cookie"));
        if (expected == 401) result.andExpect(header().string("WWW-Authenticate", "Bearer"));
        else result.andExpect(header().doesNotExist("WWW-Authenticate"));
        mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({SecurityConfiguration.class, FirebaseBearerTokenFilter.class, FirebaseIdTokenVerifier.class,
            ApiErrorWriter.class, AuthController.class})
    static class TestApplication {
        /**
         * เรียก mock แล้วส่งผลกลับให้ผู้เรียก
         *
         * @return ตัวเชื่อมต่อบริการ Firebase Authentication
         */
        @Bean FirebaseAuth firebaseAuth() { return mock(FirebaseAuth.class); }
        /**
         * เตรียม ค่าชนิด UserProfileResolver ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด UserProfileResolver
         */
        @Bean UserProfileResolver profiles() {
            return uid -> new UserProfile(uid, "member1", UserRole.MEMBER, "member-1", true);
        }
    }
}
