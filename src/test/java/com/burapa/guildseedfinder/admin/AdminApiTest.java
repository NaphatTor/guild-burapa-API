package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.service.UserProfileResolver;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.*;
import com.burapa.guildseedfinder.common.security.FirebaseBearerTokenFilter;
import com.burapa.guildseedfinder.common.security.IdTokenVerifier;
import com.burapa.guildseedfinder.common.security.SecurityConfiguration;
import com.burapa.guildseedfinder.member.Model.MemberSummary;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(classes = AdminApiTest.TestApplication.class)
@AutoConfigureMockMvc
class AdminApiTest {
    @Autowired MockMvc mvc;
    @Autowired AdminAccountDao accounts;
    @Autowired AdminMemberDao members;
    @Autowired FirebaseAccountClient firebase;
    private static final String ACCOUNT = "{\"username\":\"member1\",\"temporaryPassword\":\"test123\",\"role\":\"MEMBER\",\"memberId\":\"member-1\"}";

    @BeforeEach void setup() {
        reset(accounts, members, firebase);
        UserProfile profile = new UserProfile("uid", "member1", UserRole.MEMBER, "member-1", true);
        when(accounts.reserve(any())).thenReturn(new PendingAccount("uid", "member1", UserRole.MEMBER, "member-1"));
        when(accounts.activate(any())).thenReturn(profile); when(accounts.patch(anyString(), any())).thenReturn(profile);
        when(accounts.get(anyString())).thenReturn(profile);
        when(members.create(any())).thenReturn(new MemberSummary("member-1", "Player", null, true, 0));
        when(members.patch(anyString(), any())).thenReturn(new MemberSummary("member-1", "Player", null, false, 7));
    }

    @Test
    void allFiveEndpointsRejectUnauthenticatedMemberAndInactiveUsers() throws Exception {
        for (String token : new String[]{null, "member", "inactive"}) {
            for (MockHttpServletRequestBuilder request : requests()) {
                if (token != null) request.header("Authorization", "Bearer " + token);
                mvc.perform(request.contentType("application/json"))
                        .andExpect(status().is(token == null ? 401 : 403))
                        .andExpect(jsonPath("$.error.code").value(token == null ? "AUTHENTICATION_REQUIRED" : "ACCESS_DENIED"));
            }
        }
        verifyNoInteractions(accounts, members, firebase);
    }

    @Test
    void adminCanManageAccountsWithoutSensitiveResponseFields() throws Exception {
        mvc.perform(post("/api/v1/admin/accounts").header("Authorization", "Bearer admin")
                        .contentType("application/json").content(ACCOUNT))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.uid").value("uid"))
                .andExpect(jsonPath("$.internalEmail").doesNotExist()).andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.temporaryPassword").doesNotExist()).andExpect(content().string(not(containsString("test123"))));
        mvc.perform(patch("/api/v1/admin/accounts/uid").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/accounts/uid/reset-password").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"temporaryPassword\":\"test123\"}"))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        verify(firebase).resetPassword("uid", "test123");
    }

    @Test
    void adminCanCreateAndSoftDisableMembers() throws Exception {
        mvc.perform(post("/api/v1/admin/members").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"gameName\":\"Player\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.seedVersion").value(0));
        mvc.perform(patch("/api/v1/admin/members/member-1").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false))
                .andExpect(jsonPath("$.seedVersion").value(7));
    }

    @Test
    void invalidPayloadsUseExistingJsonErrorWithoutRejectedValues() throws Exception {
        for (String body : new String[]{"{", "null", "{}", "{\"temporaryPassword\":\"bad\"}",
                "{\"username\":\"u\",\"password\":\"DO_NOT_ECHO\"}"}) {
            mvc.perform(post("/api/v1/admin/accounts").header("Authorization", "Bearer admin")
                            .contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
                    .andExpect(content().string(not(containsString("DO_NOT_ECHO"))));
        }
        verifyNoInteractions(accounts, members, firebase);
    }

    @Test
    void conflictMissingAndDependencyFailuresUseExistingEnvelope() throws Exception {
        when(accounts.reserve(any())).thenThrow(new ConflictException());
        mvc.perform(post("/api/v1/admin/accounts").header("Authorization", "Bearer admin")
                        .contentType("application/json").content(ACCOUNT))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CONFLICT"));
        when(accounts.patch(anyString(), any())).thenThrow(new ResourceNotFoundException());
        mvc.perform(patch("/api/v1/admin/accounts/missing").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"active\":false}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
        doThrow(new DataUnavailableException()).when(firebase).resetPassword(anyString(), anyString());
        mvc.perform(post("/api/v1/admin/accounts/uid/reset-password").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"temporaryPassword\":\"test123\"}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.error.code").value("DATA_UNAVAILABLE"));
    }

    private static List<MockHttpServletRequestBuilder> requests() {
        return List.of(post("/api/v1/admin/accounts").content(ACCOUNT),
                patch("/api/v1/admin/accounts/uid").content("{\"active\":false}"),
                post("/api/v1/admin/accounts/uid/reset-password").content("{\"temporaryPassword\":\"test123\"}"),
                post("/api/v1/admin/members").content("{\"gameName\":\"Player\"}"),
                patch("/api/v1/admin/members/member-1").content("{\"active\":false}"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({SecurityConfiguration.class, FirebaseBearerTokenFilter.class, ApiErrorWriter.class,
            ApiExceptionHandler.class, AdminAccountController.class, AdminMemberController.class, AdminAccountService.class, AdminMemberService.class})
    static class TestApplication {
        @Bean AdminAccountDao accounts() { return mock(AdminAccountDao.class); }
        @Bean AdminMemberDao members() { return mock(AdminMemberDao.class); }
        @Bean com.burapa.guildseedfinder.common.cache.ReadCaches caches() { return com.burapa.guildseedfinder.common.cache.ReadCaches.disabled(); }
        @Bean FirebaseAccountClient firebase() { return mock(FirebaseAccountClient.class); }
        @Bean IdTokenVerifier verifier() {
            return token -> switch (token) {
                case "admin", "member", "inactive" -> token;
                default -> throw new BadCredentialsException("Invalid test token");
            };
        }
        @Bean UserProfileResolver profiles() {
            return uid -> switch (uid) {
                case "admin" -> AdminAccountServiceTest.ADMIN;
                case "member" -> new UserProfile(uid, "member1", UserRole.MEMBER, "member-1", true);
                default -> throw new AccessDeniedException("Inactive test profile");
            };
        }
    }
}
