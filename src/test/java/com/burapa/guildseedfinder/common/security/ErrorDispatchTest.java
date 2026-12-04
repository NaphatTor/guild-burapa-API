package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.service.UserProfileResolver;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import com.burapa.guildseedfinder.common.error.ApiExceptionHandler;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryFirestoreDao;
import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression for A1: failures that reach the servlet ERROR dispatch must keep their real status and the JSON
 * envelope instead of being re-authorized as anonymous (401/403). Runs on a real embedded server because MockMvc
 * does not perform the container ERROR dispatch.
 */
@SpringBootTest(classes = ErrorDispatchTest.TestApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"server.address=127.0.0.1", "app.cors.allowed-origins=http://localhost:4201"})
class ErrorDispatchTest {
    private static final String SECRET_DETAIL = "internal-detail-7f3a";
    private final HttpClient client = HttpClient.newHttpClient();
    @LocalServerPort int port;

    /** ทดสอบกรณี unhandledExceptionIs500EnvelopeWithoutInternalDetails */
    @Test
    void unhandledExceptionIs500EnvelopeWithoutInternalDetails() throws Exception {
        HttpResponse<String> response = send("GET", "/api/v1/test-failure", "Bearer valid-token");
        assertEquals(500, response.statusCode());
        assertEquals("{\"error\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred.\"}}", response.body());
        assertFalse(response.body().contains(SECRET_DETAIL));
        assertFalse(response.body().contains("Exception"));
    }

    /** ทดสอบกรณี frameworkErrorsKeepTheirStatusAndEnvelope */
    @Test
    void frameworkErrorsKeepTheirStatusAndEnvelope() throws Exception {
        HttpResponse<String> methodNotAllowed = send("POST", "/api/v1/members", "Bearer valid-token");
        assertEquals(405, methodNotAllowed.statusCode());
        assertTrue(methodNotAllowed.body().contains("\"code\":\"METHOD_NOT_ALLOWED\""), methodNotAllowed.body());

        HttpResponse<String> typeMismatch = send("GET", "/api/v1/test-number/not-a-number", "Bearer valid-token");
        assertEquals(400, typeMismatch.statusCode());
        assertTrue(typeMismatch.body().contains("\"code\":\"INVALID_REQUEST\""), typeMismatch.body());

        HttpResponse<String> missing = send("GET", "/api/v1/no-such-endpoint", "Bearer valid-token");
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("\"code\":\"NOT_FOUND\""), missing.body());
    }

    /** ทดสอบกรณี securityDecisionsAreUnchanged */
    @Test
    void securityDecisionsAreUnchanged() throws Exception {
        HttpResponse<String> anonymous = send("GET", "/api/v1/members", null);
        assertEquals(401, anonymous.statusCode());
        assertTrue(anonymous.body().contains("AUTHENTICATION_REQUIRED"));

        HttpResponse<String> foreignWrite = send("PUT", "/api/v1/members/other/seeds", "Bearer valid-token",
                "{\"expectedVersion\":3,\"flowerIds\":[\"flower-1\"]}");
        assertEquals(403, foreignWrite.statusCode());
        assertTrue(foreignWrite.body().contains("ACCESS_DENIED"));

        // The error path is reachable only through the container ERROR dispatch, never as a direct request.
        assertEquals(401, send("GET", "/error", null).statusCode());
        assertEquals(403, send("GET", "/error", "Bearer valid-token").statusCode());
        assertEquals(401, send("GET", "/api/v1/test-failure", null).statusCode());
    }

    /**
     * เรียก send แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param method ค่า method ชนิด String ที่เมธอดรับมา
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @param authorization ค่า authorization ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด {@code HttpResponse<String>}
     */
    private HttpResponse<String> send(String method, String path, String authorization) throws Exception {
        return send(method, path, authorization, null);
    }

    /**
     * เรียก client.send แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param method ค่า method ชนิด String ที่เมธอดรับมา
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @param authorization ค่า authorization ชนิด String ที่เมธอดรับมา
     * @param json ค่า json ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด {@code HttpResponse<String>}
     */
    private HttpResponse<String> send(String method, String path, String authorization, String json) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
        if (authorization != null) builder.header("Authorization", authorization);
        if (json != null) builder.header("Content-Type", "application/json");
        builder.method(method, json == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({SecurityConfiguration.class, FirebaseBearerTokenFilter.class, ApiErrorWriter.class, ApiExceptionHandler.class,
            MemberController.class, FailureController.class})
    static class TestApplication {
        /**
         * เตรียม ค่าชนิด IdTokenVerifier ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด IdTokenVerifier
         */
        @Bean IdTokenVerifier verifier() {
            return token -> {
                if ("valid-token".equals(token)) return "verified-uid";
                throw new BadCredentialsException("Rejected test token");
            };
        }
        /**
         * เตรียม ค่าชนิด UserProfileResolver ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด UserProfileResolver
         */
        @Bean UserProfileResolver profiles() {
            return uid -> {
                if ("verified-uid".equals(uid)) return new UserProfile(uid, "member1", UserRole.MEMBER, "member-1", true);
                throw new AccessDeniedException("Unknown test profile");
            };
        }
        /**
         * เรียก List.of แล้วส่งผลกลับให้ผู้เรียก
         *
         * @return ค่าชนิด MemberService
         */
        @Bean MemberService members() {
            return new MemberService(null) {
                /**
                 * อ่านรายการค่าในส่วน Active
                 *
                 * @return รายการข้อมูลสรุปของสมาชิก
                 */
                @Override public List<MemberSummary> listActive() { return List.of(); }
            };
        }
        /**
         * เตรียม ค่าชนิด MemberFlowerInventoryService ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด MemberFlowerInventoryService
         */
        @Bean MemberFlowerInventoryService seeds() {
            return new MemberFlowerInventoryService(new MemberFlowerInventoryFirestoreDao(null) {
                /**
                 * ส่งผลจาก save กลับให้ส่วนที่เรียกใช้
                 *
                 * @param memberId รหัสสมาชิก
                 * @param expectedVersion เลขเวอร์ชันที่หน้าเว็บอ่านมาก่อนเริ่มแก้ไข
                 * @param flowerIds รายการรหัสดอกไม้
                 * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
                 */
                @Override public MemberFlowerInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
                    throw new AssertionError("Ownership must be rejected before the DAO.");
                }
            });
        }
    }

    @RestController
    static class FailureController {
        /**
         * จัดการคำขอ HTTP ที่เข้ามายังเมธอด failure
         *
         * @return ข้อความ
         */
        @GetMapping("/api/v1/test-failure")
        String failure() { throw new IllegalStateException(SECRET_DETAIL); }

        /**
         * เรียก Long.toString แล้วส่งผลกลับให้ผู้เรียก
         *
         * @param value ค่า value ที่มากับเส้นทาง URL
         * @return ข้อความ
         */
        @GetMapping("/api/v1/test-number/{value}")
        String number(@PathVariable long value) { return Long.toString(value); }
    }
}
