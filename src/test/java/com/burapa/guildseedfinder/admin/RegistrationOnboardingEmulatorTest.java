package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.registration.service.MembershipRegistrationService;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Synthetic accounts, exact loopback emulators, no production credential discovery. */
@EnabledIfEnvironmentVariable(named = "RUN_TRANSACTION_EMULATOR_TEST", matches = "true")
class RegistrationOnboardingEmulatorTest {
    static Firestore db;
    static FirebaseApp app;
    static FirebaseAuth auth;
    static MembershipRegistrationService service;
    static final Gson JSON = new Gson();
    static final UserProfile ADMIN = new UserProfile("onboarding-admin", "admin", UserRole.ADMIN, null, true);

    @BeforeAll static void connect() {
        TransactionEmulatorTest.requireTarget(System.getenv("FIRESTORE_EMULATOR_HOST"),
                System.getenv("FIREBASE_AUTH_EMULATOR_HOST"), System.getenv("GOOGLE_APPLICATION_CREDENTIALS"));
        db = FirestoreOptions.newBuilder().setProjectId("burapa-ed6dd").setEmulatorHost("127.0.0.1:8083").build().getService();
        app = FirebaseApp.initializeApp(FirebaseOptions.builder().setProjectId("burapa-ed6dd")
                .setCredentials(GoogleCredentials.create(new AccessToken("emulator-only", null))).build(), "onboarding-tests");
        auth = FirebaseAuth.getInstance(app);
        service = new MembershipRegistrationService(db, auth);
    }

    @AfterAll static void close() throws Exception {
        if (db != null) db.close();
        if (app != null) app.delete();
    }

    /**
     * เรียก JSON.fromJson แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param action ค่า action ชนิด String ที่เมธอดรับมา
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด JsonObject
     */
    static JsonObject authentication(String action, Map<String, Object> body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:9098/identitytoolkit.googleapis.com/v1/accounts:"
                + action + "?key=demo-key")).timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(JSON.toJson(body))).build();
        try (HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode(), "Local Firebase operation failed: " + action);
            return JSON.fromJson(response.body(), JsonObject.class);
        }
    }

    /**
     * เรียก authentication แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param subject ค่า subject ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด JsonObject
     */
    static JsonObject google(String subject) throws Exception {
        String credential = JSON.toJson(Map.of("sub", subject, "email", subject + "@example.test", "email_verified", true));
        return authentication("signInWithIdp", Map.of("requestUri", "http://localhost", "returnSecureToken", true,
                "postBody", "providerId=google.com&id_token=" + URLEncoder.encode(credential, StandardCharsets.UTF_8)));
    }

    /** ทดสอบกรณี googleOnboardingRequiresPasswordThenAdminAndBothLoginMethodsKeepOneUid */
    @Test void googleOnboardingRequiresPasswordThenAdminAndBothLoginMethodsKeepOneUid() throws Exception {
        String subject = "onboard-" + UUID.randomUUID();
        String username = "member." + UUID.randomUUID().toString().substring(0, 8);
        String password = "local-only-secret";
        JsonObject google = google(subject);
        String uid = google.get("localId").getAsString();
        Map<String, Object> form = Map.of("gameName", "Synthetic onboarding member", "username", username);
        assertEquals("NEW", service.status(uid).status());
        assertEquals("SETUP", service.submit(uid, form).status());
        assertTrue(service.pending(ADMIN).isEmpty());
        String member = "onboarding-" + UUID.randomUUID();
        db.collection("members").document(member).create(Map.of("gameName", "Synthetic onboarding member", "active", true)).get(10, TimeUnit.SECONDS);
        Map<String, Object> approval = Map.of("username", username, "memberId", member);
        assertThrows(ConflictException.class, () -> service.approve(ADMIN, uid, approval));
        assertFalse(db.collection("users").document(uid).get().get(10, TimeUnit.SECONDS).exists());

        JsonObject linked = authentication("signUp", Map.of("idToken", google.get("idToken").getAsString(),
                "email", username + "@burapa-ed6dd.firebaseapp.com", "password", password, "returnSecureToken", true));
        assertEquals(uid, linked.get("localId").getAsString());
        assertEquals("PENDING", service.submit(uid, form).status());
        assertEquals("PENDING", service.submit(uid, form).status(), "lost responses are safe to retry");
        assertFalse(db.collection("registrations").document(uid).get().get(10, TimeUnit.SECONDS).contains("password"));
        assertFalse(db.collection("users").document(uid).get().get(10, TimeUnit.SECONDS).exists());
        String otherUid = google("other-" + UUID.randomUUID()).get("localId").getAsString();
        assertThrows(ConflictException.class, () -> service.submit(otherUid, form));

        UserProfile profile = service.approve(ADMIN, uid, approval);
        assertEquals(uid, profile.uid()); assertEquals(username, profile.username());
        assertEquals(UserRole.MEMBER, profile.role()); assertTrue(profile.active());
        assertEquals(uid, service.approve(ADMIN, uid, approval).uid());
        assertEquals("APPROVED", service.status(uid).status());
        assertEquals(uid, google(subject).get("localId").getAsString());
        assertEquals(uid, authentication("signInWithPassword", Map.of("email", username + "@burapa-ed6dd.firebaseapp.com",
                "password", password, "returnSecureToken", true)).get("localId").getAsString());
    }
}
