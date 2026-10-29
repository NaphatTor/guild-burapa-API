package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserProfileResolver;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import com.burapa.guildseedfinder.common.error.ApiExceptionHandler;
import com.burapa.guildseedfinder.member.MemberController;
import com.burapa.guildseedfinder.member.MemberService;
import com.burapa.guildseedfinder.member.MemberSummary;
import com.burapa.guildseedfinder.member.SeedDao;
import com.burapa.guildseedfinder.member.SeedInventory;
import com.burapa.guildseedfinder.member.SeedService;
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

    @Test
    void unhandledExceptionIs500EnvelopeWithoutInternalDetails() throws Exception {
        var response = send("GET", "/api/v1/test-failure", "Bearer valid-token");
        assertEquals(500, response.statusCode());
        assertEquals("{\"error\":{\"code\":\"INTERNAL_ERROR\",\"message\":\"An unexpected error occurred.\"}}", response.body());
        assertFalse(response.body().contains(SECRET_DETAIL));
        assertFalse(response.body().contains("Exception"));
    }

    @Test
    void frameworkErrorsKeepTheirStatusAndEnvelope() throws Exception {
        var methodNotAllowed = send("POST", "/api/v1/members", "Bearer valid-token");
        assertEquals(405, methodNotAllowed.statusCode());
        assertTrue(methodNotAllowed.body().contains("\"code\":\"METHOD_NOT_ALLOWED\""), methodNotAllowed.body());

        var typeMismatch = send("GET", "/api/v1/test-number/not-a-number", "Bearer valid-token");
        assertEquals(400, typeMismatch.statusCode());
        assertTrue(typeMismatch.body().contains("\"code\":\"INVALID_REQUEST\""), typeMismatch.body());

        var missing = send("GET", "/api/v1/no-such-endpoint", "Bearer valid-token");
        assertEquals(404, missing.statusCode());
        assertTrue(missing.body().contains("\"code\":\"NOT_FOUND\""), missing.body());
    }

    @Test
    void securityDecisionsAreUnchanged() throws Exception {
        var anonymous = send("GET", "/api/v1/members", null);
        assertEquals(401, anonymous.statusCode());
        assertTrue(anonymous.body().contains("AUTHENTICATION_REQUIRED"));

        var foreignWrite = send("PUT", "/api/v1/members/other/seeds", "Bearer valid-token",
                "{\"expectedVersion\":3,\"flowerIds\":[\"flower-1\"]}");
        assertEquals(403, foreignWrite.statusCode());
        assertTrue(foreignWrite.body().contains("ACCESS_DENIED"));

        // The error path is reachable only through the container ERROR dispatch, never as a direct request.
        assertEquals(401, send("GET", "/error", null).statusCode());
        assertEquals(403, send("GET", "/error", "Bearer valid-token").statusCode());
        assertEquals(401, send("GET", "/api/v1/test-failure", null).statusCode());
    }

    private HttpResponse<String> send(String method, String path, String authorization) throws Exception {
        return send(method, path, authorization, null);
    }

    private HttpResponse<String> send(String method, String path, String authorization, String json) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path));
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
        @Bean IdTokenVerifier verifier() {
            return token -> {
                if ("valid-token".equals(token)) return "verified-uid";
                throw new BadCredentialsException("Rejected test token");
            };
        }
        @Bean UserProfileResolver profiles() {
            return uid -> {
                if ("verified-uid".equals(uid)) return new UserProfile(uid, "member1", UserRole.MEMBER, "member-1", true);
                throw new AccessDeniedException("Unknown test profile");
            };
        }
        @Bean MemberService members() {
            return new MemberService(null) {
                @Override public List<MemberSummary> listActive() { return List.of(); }
            };
        }
        @Bean SeedService seeds() {
            return new SeedService(new SeedDao(null) {
                @Override public SeedInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
                    throw new AssertionError("Ownership must be rejected before the DAO.");
                }
            });
        }
    }

    @RestController
    static class FailureController {
        @GetMapping("/api/v1/test-failure")
        String failure() { throw new IllegalStateException(SECRET_DETAIL); }

        @GetMapping("/api/v1/test-number/{value}")
        String number(@PathVariable long value) { return Long.toString(value); }
    }
}
