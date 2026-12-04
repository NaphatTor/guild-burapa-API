package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.admin.performance.controller.GuildLeagueAdminController;
import com.burapa.guildseedfinder.performance.controller.GuildLeaguePerformanceController;
import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;
import com.burapa.guildseedfinder.performance.Model.ScoreChangeAction;
import com.burapa.guildseedfinder.performance.Model.ScoreHistoryEntry;
import com.burapa.guildseedfinder.performance.Model.ScoreValue;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.service.UserProfileResolver;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.*;
import com.burapa.guildseedfinder.common.security.FirebaseBearerTokenFilter;
import com.burapa.guildseedfinder.common.security.IdTokenVerifier;
import com.burapa.guildseedfinder.common.security.SecurityConfiguration;
import com.burapa.guildseedfinder.member.service.MemberService;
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
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.burapa.guildseedfinder.common.cache.ApiReadCaches;

@SpringBootTest(classes = GuildLeaguePerformanceApiTest.TestApplication.class)
@AutoConfigureMockMvc
class GuildLeaguePerformanceApiTest {
    @Autowired MockMvc mvc;
    @Autowired GuildLeaguePerformanceFirestoreDao dao;
    @Autowired MemberService members;

    /** เตรียมข้อมูลและตัวช่วยก่อนทดสอบแต่ละกรณี */
    @BeforeEach void setup() {
        reset(dao, members);
        when(dao.threshold()).thenReturn(230);
        when(dao.rounds()).thenReturn(List.of(new CompetitionRound(6, "2026-10-25"), new CompetitionRound(7, "2026-11-01")));
        when(dao.latestDonations()).thenReturn(Map.of("m-1", new DonationRecord(6980, "2026-10-25")));
        when(dao.scoresForRounds(any())).thenReturn(List.of(new ScoreEntry("m-1", 6, ScoreKind.SCORE, 0)));
        when(members.listActive()).thenReturn(List.of(new MemberSummary("m-1", "Player A", null, true, 0)));
        when(dao.createRound(any(), any())).thenAnswer(call -> call.getArgument(0));
        when(dao.addDonation(any(), any(), any())).thenAnswer(call -> call.getArgument(1));
        when(dao.saveThreshold(anyInt(), any())).thenAnswer(call -> call.getArgument(0));
    }

    /** ทดสอบกรณี membersAndAdminsCanReadButAnonymousAndInactiveCannot */
    @Test
    void membersAndAdminsCanReadButAnonymousAndInactiveCannot() throws Exception {
        mvc.perform(get("/api/v1/performance")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/performance/rounds")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/performance").header("Authorization", "Bearer inactive")).andExpect(status().isForbidden());
        for (String token : new String[]{"member", "admin"}) {
            mvc.perform(get("/api/v1/performance").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.passThreshold").value(230))
                    .andExpect(jsonPath("$.rounds[1].roundNo").value(7))
                    .andExpect(jsonPath("$.members[0].scores[0].kind").value("SCORE"))
                    .andExpect(jsonPath("$.members[0].scores[0].score").value(0))
                    .andExpect(jsonPath("$.members[0].donation.total").value(6980));
            mvc.perform(get("/api/v1/performance/rounds").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.passThreshold").value(230))
                    .andExpect(jsonPath("$.rounds.length()").value(2)).andExpect(jsonPath("$.members").doesNotExist());
        }
    }

    /** ทดสอบกรณี everyAdminWriteRejectsAnonymousMemberAndInactive */
    @Test
    void everyAdminWriteRejectsAnonymousMemberAndInactive() throws Exception {
        for (String token : new String[]{null, "member", "inactive"}) {
            for (MockHttpServletRequestBuilder request : writes()) {
                if (token != null) request.header("Authorization", "Bearer " + token);
                mvc.perform(request.contentType("application/json"))
                        .andExpect(status().is(token == null ? 401 : 403));
            }
        }
        verify(dao, never()).createRound(any(), any());
        verify(dao, never()).saveScores(anyInt(), any(), any(), any());
        verify(dao, never()).addDonation(any(), any(), any());
        verify(dao, never()).saveThreshold(anyInt(), any());
        verify(dao, never()).updateRoundDate(anyInt(), any(), any());
    }

    /** ทดสอบกรณี adminCanCreateRoundsSaveScoresDonationsAndThreshold */
    @Test
    void adminCanCreateRoundsSaveScoresDonationsAndThreshold() throws Exception {
        mvc.perform(post("/api/v1/admin/performance/rounds").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"roundNo\":8,\"date\":\"2026-11-08\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.roundNo").value(8));
        mvc.perform(put("/api/v1/admin/performance/rounds/7/scores").header("Authorization", "Bearer admin")
                        .contentType("application/json")
                        .content("{\"entries\":[{\"memberId\":\"m-1\",\"kind\":\"SCORE\",\"score\":0},{\"memberId\":\"m-2\",\"kind\":\"NO_SCORE\"}]}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/admin/performance/members/m-1/donations").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"total\":6980,\"recordedOn\":\"2026-10-25\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.total").value(6980));
        mvc.perform(put("/api/v1/admin/performance/settings").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"passThreshold\":250}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.passThreshold").value(250));
    }

    /** ทดสอบกรณี invalidInputAndConflictsUseTheExistingEnvelope */
    @Test
    void invalidInputAndConflictsUseTheExistingEnvelope() throws Exception {
        mvc.perform(get("/api/v1/performance?recentRounds=abc").header("Authorization", "Bearer member"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        mvc.perform(put("/api/v1/admin/performance/rounds/07/scores").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"entries\":[{\"memberId\":\"m-1\",\"kind\":\"ABSENT\"}]}"))
                .andExpect(status().isBadRequest());
        when(dao.createRound(any(), any())).thenThrow(new ConflictException());
        mvc.perform(post("/api/v1/admin/performance/rounds").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"roundNo\":7,\"date\":\"2026-11-01\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CONFLICT"));
        when(dao.memberIsActive("left-1")).thenReturn(false);
        mvc.perform(get("/api/v1/performance/members/left-1/scores").header("Authorization", "Bearer member"))
                .andExpect(status().isNotFound());
        doThrow(new DataUnavailableException()).when(dao).saveScores(anyInt(), any(), any(), any());
        mvc.perform(put("/api/v1/admin/performance/rounds/7/scores").header("Authorization", "Bearer admin")
                        .contentType("application/json").content("{\"entries\":[{\"memberId\":\"m-1\",\"kind\":\"ABSENT\"}]}"))
                .andExpect(status().isServiceUnavailable());
    }

    /** ทดสอบกรณี standingsAreReadableByMembersAndHistoryOnlyByAdmins */
    @Test
    void standingsAreReadableByMembersAndHistoryOnlyByAdmins() throws Exception {
        when(dao.scoresForRounds(List.of(7))).thenReturn(List.of(new ScoreEntry("m-1", 7, ScoreKind.SCORE, 0)));
        when(dao.scoresForRounds(List.of(6))).thenReturn(List.of(new ScoreEntry("m-1", 6, ScoreKind.SCORE, 500)));
        mvc.perform(get("/api/v1/performance/standings")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/performance/standings").header("Authorization", "Bearer member"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.roundNo").value(7))
                .andExpect(jsonPath("$.previousRoundNo").value(6))
                .andExpect(jsonPath("$.entries[0].rank").value(1)).andExpect(jsonPath("$.entries[0].score").value(0))
                .andExpect(jsonPath("$.entries[0].scoreChange").value(-500));
        mvc.perform(get("/api/v1/performance/standings?roundNo=abc").header("Authorization", "Bearer member"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/api/v1/admin/performance/rounds/7/history")).andExpect(status().isUnauthorized());
        for (String token : new String[]{"member", "inactive"})
            mvc.perform(get("/api/v1/admin/performance/rounds/7/history").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCESS_DENIED"));
        verify(dao, never()).scoreHistory(anyInt());
        when(dao.scoreHistory(7)).thenReturn(List.of(new ScoreHistoryEntry("h1", 7, "m-1", "Player A", "admin", "admin1",
                "2026-11-19T07:00:00Z", ScoreChangeAction.SCORE_CHANGE, new ScoreValue(ScoreKind.SCORE, 100), new ScoreValue(ScoreKind.SCORE, 0))));
        mvc.perform(get("/api/v1/admin/performance/rounds/7/history").header("Authorization", "Bearer admin"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].action").value("SCORE_CHANGE"))
                .andExpect(jsonPath("$[0].before.score").value(100)).andExpect(jsonPath("$[0].after.score").value(0))
                .andExpect(jsonPath("$[0].actorName").value("admin1"));
    }

    /**
     * เรียก List.of แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return รายการค่าชนิด MockHttpServletRequestBuilder
     */
    private static List<MockHttpServletRequestBuilder> writes() {
        return List.of(post("/api/v1/admin/performance/rounds").content("{\"roundNo\":8,\"date\":\"2026-11-08\"}"),
                patch("/api/v1/admin/performance/rounds/8").content("{\"date\":\"2026-11-09\"}"),
                put("/api/v1/admin/performance/rounds/7/scores").content("{\"entries\":[{\"memberId\":\"m-1\",\"kind\":\"ABSENT\"}]}"),
                post("/api/v1/admin/performance/members/m-1/donations").content("{\"total\":1,\"recordedOn\":\"2026-10-25\"}"),
                put("/api/v1/admin/performance/settings").content("{\"passThreshold\":250}"));
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import({SecurityConfiguration.class, FirebaseBearerTokenFilter.class, ApiErrorWriter.class, ApiExceptionHandler.class,
            GuildLeaguePerformanceController.class, GuildLeagueAdminController.class, GuildLeaguePerformanceService.class})
    static class TestApplication {
        /**
         * เรียก mock แล้วส่งผลกลับให้ผู้เรียก
         *
         * @return ค่าชนิด GuildLeaguePerformanceFirestoreDao
         */
        @Bean GuildLeaguePerformanceFirestoreDao dao() { return mock(GuildLeaguePerformanceFirestoreDao.class); }
        /**
         * เรียก mock แล้วส่งผลกลับให้ผู้เรียก
         *
         * @return ค่าชนิด MemberService
         */
        @Bean MemberService members() { return mock(MemberService.class); }
        /**
         * เรียก ApiReadCaches.disabled แล้วส่งผลกลับให้ผู้เรียก
         *
         * @return ค่าชนิด ApiReadCaches
         */
        @Bean ApiReadCaches caches() { return ApiReadCaches.disabled(); }
        /**
         * เตรียม ค่าชนิด IdTokenVerifier ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด IdTokenVerifier
         */
        @Bean IdTokenVerifier verifier() {
            return token -> switch (token) {
                case "admin", "member", "inactive" -> token;
                default -> throw new BadCredentialsException("Invalid test token");
            };
        }
        /**
         * เตรียม ค่าชนิด UserProfileResolver ให้ Spring นำไปใช้งาน
         *
         * @return ค่าชนิด UserProfileResolver
         */
        @Bean UserProfileResolver profiles() {
            return uid -> switch (uid) {
                case "admin" -> new UserProfile(uid, "admin1", UserRole.ADMIN, null, true);
                case "member" -> new UserProfile(uid, "member1", UserRole.MEMBER, "m-1", true);
                default -> throw new AccessDeniedException("Inactive test profile");
            };
        }
    }
}
