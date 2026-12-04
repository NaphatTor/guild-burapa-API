package com.burapa.guildseedfinder.common.security;

import com.burapa.guildseedfinder.auth.controller.AuthController;
import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.service.UserProfileResolver;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.DataUnavailableException;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import com.burapa.guildseedfinder.common.error.ApiExceptionHandler;
import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryFirestoreDao;
import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryService;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.burapa.guildseedfinder.common.web.FirestoreReadinessProbe;
import com.burapa.guildseedfinder.common.web.HealthController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.burapa.guildseedfinder.flower.Model.FlowerName;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;

@SpringBootTest(classes = SecurityFoundationTest.TestApplication.class)
@AutoConfigureMockMvc
class SecurityFoundationTest {
    @Autowired MockMvc mvc;
    @Autowired TestProbe probe;
    @Autowired TestMemberService members;
    @Autowired TestFlowerService flowers;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach
    void resetProbe() { probe.ready = true; members.fail = false; flowers.fail = false; }

    /** ทดสอบกรณี processHealthIsPublicAndDoesNotNeedFirestore */
    @Test
    void processHealthIsPublicAndDoesNotNeedFirestore() throws Exception {
        probe.ready = false;
        mvc.perform(get("/api/v1/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    /** ทดสอบกรณี readinessReportsDependencyFailureWithoutLeakingDetails */
    @Test
    void readinessReportsDependencyFailureWithoutLeakingDetails() throws Exception {
        mvc.perform(get("/api/v1/health/ready")).andExpect(status().isOk()).andExpect(content().json("{\"status\":\"UP\"}"));
        probe.ready = false;
        mvc.perform(get("/api/v1/health/ready")).andExpect(status().isServiceUnavailable()).andExpect(content().json("{\"status\":\"DOWN\"}"));
    }

    /** ทดสอบกรณี missingTokenHasJson401AndNoSession */
    @Test
    void missingTokenHasJson401AndNoSession() throws Exception {
        mvc.perform(get("/api/v1/test-secured"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
    }

    /** ทดสอบกรณี invalidExpiredMalformedAndDuplicatedHeadersAreRejected */
    @Test
    void invalidExpiredMalformedAndDuplicatedHeadersAreRejected() throws Exception {
        for (String header : new String[]{"Bearer invalid", "Bearer expired", "Bearer ", "Basic dXNlcjpwYXNz", "Bearer token extra"}) {
            mvc.perform(get("/api/v1/test-secured").header("Authorization", header))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value("AUTHENTICATION_REQUIRED"));
        }
        mvc.perform(get("/api/v1/test-secured").header("Authorization", "Bearer valid-token", "Bearer valid-token"))
                .andExpect(status().isUnauthorized());
    }

    /** ทดสอบกรณี validTokenProvidesUidAndDoesNotCarryAuthenticationToNextRequest */
    @Test
    void validTokenProvidesUidAndDoesNotCarryAuthenticationToNextRequest() throws Exception {
        mvc.perform(get("/api/v1/test-secured").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uid").value("verified-uid"))
                .andExpect(header().doesNotExist("Set-Cookie"));
        mvc.perform(get("/api/v1/test-secured")).andExpect(status().isUnauthorized());
    }

    /** ทดสอบกรณี authMeReturnsVerifiedActiveProfile */
    @Test
    void authMeReturnsVerifiedActiveProfile() throws Exception {
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uid").value("verified-uid"))
                .andExpect(jsonPath("$.username").value("member1"))
                .andExpect(jsonPath("$.role").value("MEMBER"))
                .andExpect(jsonPath("$.memberId").value("member-1"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.name").doesNotExist());
    }

    /** ทดสอบกรณี missingAndInactiveProfilesAreDenied */
    @Test
    void missingAndInactiveProfilesAreDenied() throws Exception {
        for (String token : new String[]{"missing-profile-token", "inactive-token"}) {
            mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        }
    }

    /** ทดสอบกรณี onboardingRequiresValidTokenButDoesNotGrantInventoryOrAdminRoles */
    @Test
    void onboardingRequiresValidTokenButDoesNotGrantInventoryOrAdminRoles() throws Exception {
        mvc.perform(get("/api/v1/auth/registration")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/registration").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/registration").header("Authorization", "Bearer missing-profile-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uid").value("missing-uid"));
        mvc.perform(post("/api/v1/auth/registration").header("Authorization", "Bearer missing-profile-token"))
                .andExpect(status().isOk());
        for (String path : new String[]{"/api/v1/members", "/api/v1/admin/test", "/api/v1/auth/me", "/api/v1/auth/registration/extra"}) {
            mvc.perform(get(path).header("Authorization", "Bearer missing-profile-token"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(patch("/api/v1/auth/registration").header("Authorization", "Bearer missing-profile-token"))
                .andExpect(status().isForbidden());
    }

    /** ทดสอบกรณี firestoreFailureReturns503RatherThanEmptyProfile */
    @Test
    void firestoreFailureReturns503RatherThanEmptyProfile() throws Exception {
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer store-down-token"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("DATA_UNAVAILABLE"));
    }

    /** ทดสอบกรณี adminAreaRequiresAdminRole */
    @Test
    void adminAreaRequiresAdminRole() throws Exception {
        mvc.perform(get("/api/v1/admin/test").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/test").header("Authorization", "Bearer admin-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.uid").value("admin-uid"));
    }

    /** ทดสอบกรณี memberAndFlowerListsRequireActiveProfileAndReportDataFailures */
    @Test
    void memberAndFlowerListsRequireActiveProfileAndReportDataFailures() throws Exception {
        mvc.perform(get("/api/v1/members")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/flowers").header("Authorization", "Bearer inactive-token"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/members").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].memberId").value("member-1"));
        mvc.perform(get("/api/v1/flowers").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].flowerId").value("flower-1"));
        members.fail = true;
        mvc.perform(get("/api/v1/members").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("DATA_UNAVAILABLE"));
        flowers.fail = true;
        mvc.perform(get("/api/v1/flowers").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("DATA_UNAVAILABLE"));
    }

    /** ทดสอบกรณี creatingFlowerUsesVerifiedUidAndRejectsInvalidName */
    @Test
    void creatingFlowerUsesVerifiedUidAndRejectsInvalidName() throws Exception {
        mvc.perform(post("/api/v1/flowers").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"name\":\" New Flower \"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("New Flower"));
        mvc.perform(post("/api/v1/flowers").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        mvc.perform(post("/api/v1/flowers").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    /** ทดสอบกรณี seedWriteEnforcesOwnershipAndVersion */
    @Test
    void seedWriteEnforcesOwnershipAndVersion() throws Exception {
        mvc.perform(get("/api/v1/members/member-1/seeds").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seedVersion").value(3));
        mvc.perform(put("/api/v1/members/other/seeds").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"expectedVersion\":3,\"flowerIds\":[\"flower-1\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/members/member-1/seeds").header("Authorization", "Bearer valid-token")
                        .contentType("application/json").content("{\"expectedVersion\":2,\"flowerIds\":[\"flower-1\"]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CONFLICT"));
        mvc.perform(put("/api/v1/members/other/seeds").header("Authorization", "Bearer admin-token")
                        .contentType("application/json").content("{\"expectedVersion\":3,\"flowerIds\":[\"flower-1\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seedVersion").value(4));
    }

    /** ทดสอบกรณี allowedCorsPreflightSupportsBearerButOtherOriginsAreRejected */
    @Test
    void allowedCorsPreflightSupportsBearerButOtherOriginsAreRejected() throws Exception {
        mvc.perform(options("/api/v1/test-secured").header("Origin", "http://localhost:4201")
                        .header("Access-Control-Request-Method", "GET").header("Access-Control-Request-Headers", "authorization"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4201"));
        mvc.perform(options("/api/v1/test-secured").header("Origin", "https://untrusted.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    /** ทดสอบกรณี authenticatedRequestsOutsideApiAreDeniedWithJson403 */
    @Test
    void authenticatedRequestsOutsideApiAreDeniedWithJson403() throws Exception {
        mvc.perform(get("/outside-api").header("Authorization", "Bearer valid-token"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({SecurityConfiguration.class, FirebaseBearerTokenFilter.class, ApiErrorWriter.class, ApiExceptionHandler.class,
            HealthController.class, AuthController.class, MemberController.class, FlowerController.class, ProbeController.class})
    static class TestApplication {
        /**
         * เตรียม ค่าชนิด IdTokenVerifier ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด IdTokenVerifier
         */
        @Bean IdTokenVerifier verifier() {
            return token -> {
                return switch (token) {
                    case "valid-token" -> "verified-uid";
                    case "admin-token" -> "admin-uid";
                    case "inactive-token" -> "inactive-uid";
                    case "missing-profile-token" -> "missing-uid";
                    case "store-down-token" -> "down-uid";
                    default -> throw new BadCredentialsException("Rejected test token");
                };
            };
        }
        /**
         * เตรียม ค่าชนิด UserProfileResolver ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด UserProfileResolver
         */
        @Bean UserProfileResolver profiles() {
            return uid -> switch (uid) {
                case "verified-uid" -> new UserProfile(uid, "member1", UserRole.MEMBER, "member-1", true);
                case "admin-uid" -> new UserProfile(uid, "admin1", UserRole.ADMIN, null, true);
                case "inactive-uid", "missing-uid" -> throw new AccessDeniedException("Inactive or missing test profile");
                case "down-uid" -> throw new DataUnavailableException();
                default -> throw new AccessDeniedException("Unknown test profile");
            };
        }
        /**
         * เตรียม ค่าชนิด TestProbe ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด TestProbe
         */
        @Bean TestProbe probe() { return new TestProbe(); }
        /**
         * เตรียม ค่าชนิด TestMemberService ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด TestMemberService
         */
        @Bean TestMemberService members() { return new TestMemberService(); }
        /**
         * เตรียม ค่าชนิด TestFlowerService ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด TestFlowerService
         */
        @Bean TestFlowerService flowers() { return new TestFlowerService(); }
        /**
         * เตรียม ค่าชนิด MemberFlowerInventoryService ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด MemberFlowerInventoryService
         */
        @Bean MemberFlowerInventoryService seeds() { return new MemberFlowerInventoryService(new TestSeedDao()); }
    }

    static class TestProbe extends FirestoreReadinessProbe {
        boolean ready = true;
        /** สร้าง TestProbe และเตรียมค่าที่คลาสนี้ใช้ */
        TestProbe() { super(null); }
        /**
         * ตรวจว่าใช่หรือไม่ค่าในส่วน Ready
         *
         * @return ผลการตรวจสอบ (true หรือ false)
         */
        @Override public boolean isReady() { return ready; }
    }

    static class TestMemberService extends MemberService {
        boolean fail;
        /** สร้าง TestMemberService และเตรียมค่าที่คลาสนี้ใช้ */
        TestMemberService() { super(null); }
        /**
         * อ่านรายการค่าในส่วน Active
         *
         * @return รายการข้อมูลสรุปของสมาชิก
         */
        @Override public List<MemberSummary> listActive() {
            if (fail) throw new DataUnavailableException();
            return List.of(new MemberSummary("member-1", "Member One", null, true, 0));
        }
    }

    static class TestFlowerService extends FlowerService {
        boolean fail;
        /** สร้าง TestFlowerService และเตรียมค่าที่คลาสนี้ใช้ */
        TestFlowerService() { super(null); }
        /**
         * อ่านรายการค่าในส่วน Active
         *
         * @return รายการข้อมูลสรุปดอกไม้
         */
        @Override public List<FlowerSummary> listActive() {
            if (fail) throw new DataUnavailableException();
            return List.of(new FlowerSummary("flower-1", "Flower One", "flower one", true));
        }
        /**
         * ส่งผลจาก create กลับให้ส่วนที่เรียกใช้
         *
         * @param name ชื่อที่จะนำไปใช้
         * @param uid รหัสบัญชีผู้ใช้ใน Firebase
         * @return ข้อมูลสรุปดอกไม้
         */
        @Override public FlowerSummary create(String name, String uid) {
            String normalized = FlowerName.normalize(name);
            if (!"verified-uid".equals(uid)) throw new AssertionError("Unexpected UID");
            return new FlowerSummary("new-flower", name.strip(), normalized, true);
        }
    }

    static class TestSeedDao extends MemberFlowerInventoryFirestoreDao {
        /** สร้าง TestSeedDao และเตรียมค่าที่คลาสนี้ใช้ */
        TestSeedDao() { super(null); }
        /**
         * ส่งผลจาก load กลับให้ส่วนที่เรียกใช้
         *
         * @param memberId รหัสสมาชิก
         * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
         */
        @Override public MemberFlowerInventory load(String memberId) {
            return new MemberFlowerInventory(memberId, 3, List.of("flower-1"));
        }
        /**
         * ส่งผลจาก save กลับให้ส่วนที่เรียกใช้
         *
         * @param memberId รหัสสมาชิก
         * @param expectedVersion เลขเวอร์ชันที่หน้าเว็บอ่านมาก่อนเริ่มแก้ไข
         * @param flowerIds รายการรหัสดอกไม้
         * @return รายการดอกไม้ของสมาชิกพร้อมเลขเวอร์ชัน
         */
        @Override public MemberFlowerInventory save(String memberId, long expectedVersion, List<String> flowerIds) {
            if (expectedVersion != 3) throw new ConflictException();
            return new MemberFlowerInventory(memberId, 4, flowerIds);
        }
    }

    @RestController
    static class ProbeController {
        /**
         * จัดการคำขอ HTTP ที่เข้ามายังเมธอด registration
         *
         * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
         * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
         */
        @GetMapping("/api/v1/auth/registration")
        Map<String, String> registration(Principal principal) { return Map.of("uid", principal.getName()); }

        /**
         * จัดการคำขอ HTTP ที่เข้ามายังเมธอด register
         *
         * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
         * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
         */
        @PostMapping("/api/v1/auth/registration")
        Map<String, String> register(Principal principal) { return Map.of("uid", principal.getName()); }

        /**
         * จัดการคำขอ HTTP ที่เข้ามายังเมธอด secured
         *
         * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
         * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
         */
        @GetMapping("/api/v1/test-secured")
        Map<String, String> secured(Principal principal) { return Map.of("uid", principal.getName()); }

        /**
         * จัดการคำขอ HTTP ที่เข้ามายังเมธอด admin
         *
         * @param principal ตัวแทนบัญชีผู้ใช้ที่ผ่านการยืนยันตัวตน
         * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, String>}
         */
        @GetMapping("/api/v1/admin/test")
        Map<String, String> admin(Principal principal) { return Map.of("uid", principal.getName()); }
    }
}
