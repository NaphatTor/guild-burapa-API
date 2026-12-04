package com.burapa.guildseedfinder.flower.service;

import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.flower.Model.FlowerSummary;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.ApiErrorWriter;
import com.burapa.guildseedfinder.common.error.ApiExceptionHandler;
import com.burapa.guildseedfinder.common.error.ConflictException;
import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Regression for A3: a deactivated flower name can be re-enabled by an ADMIN only; members and active names keep 409. */
class FlowerReactivationTest {
    // ---- DAO: only a document that exists with active=false is re-enabled, in one transaction --------------------------
    private final Firestore firestore = mock(Firestore.class);
    private final Transaction transaction = mock(Transaction.class);
    private final DocumentReference reference = mock(DocumentReference.class);

    /**
     * เรียก ApiFutures.immediateFuture แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param exists ค่า exists ชนิด boolean ที่เมธอดรับมา
     * @param active สถานะเปิดใช้งาน
     * @return ค่าชนิด FlowerDao
     */
    @SuppressWarnings("unchecked")
    private FlowerDao dao(boolean exists, Boolean active) throws Exception {
        CollectionReference flowers = mock(CollectionReference.class);
        when(firestore.collection("flowers")).thenReturn(flowers);
        when(flowers.document("id-1")).thenReturn(reference);
        DocumentSnapshot snapshot = mock(DocumentSnapshot.class);
        when(snapshot.exists()).thenReturn(exists);
        when(snapshot.getBoolean("active")).thenReturn(active);
        when(transaction.get(reference)).thenReturn(ApiFutures.immediateFuture(snapshot));
        when(firestore.runTransaction(any(Transaction.Function.class))).thenAnswer(invocation -> {
            Transaction.Function<?> function = invocation.getArgument(0);
            return ApiFutures.immediateFuture(function.updateCallback(transaction));
        });
        return new FlowerDao(firestore);
    }

    /** ทดสอบกรณี daoReactivatesOnlyAnExistingInactiveDocument */
    @Test
    void daoReactivatesOnlyAnExistingInactiveDocument() throws Exception {
        Optional<FlowerSummary> result = dao(true, false).reactivateInactive("Galaxy", "galaxy", "id-1");
        assertEquals(Optional.of(new FlowerSummary("id-1", "Galaxy", "galaxy", true)), result);
        verify(transaction).update(eq(reference), anyMap());
    }

    /** ทดสอบกรณี daoLeavesActiveMissingAndMalformedDocumentsAlone */
    @Test
    void daoLeavesActiveMissingAndMalformedDocumentsAlone() throws Exception {
        assertTrue(dao(true, true).reactivateInactive("Galaxy", "galaxy", "id-1").isEmpty());
        assertTrue(dao(false, null).reactivateInactive("Galaxy", "galaxy", "id-1").isEmpty());
        assertTrue(dao(true, null).reactivateInactive("Galaxy", "galaxy", "id-1").isEmpty());
        verify(transaction, never()).update(any(DocumentReference.class), anyMap());
        verify(transaction, never()).create(any(DocumentReference.class), anyMap());
    }

    // ---- Controller: role decides whether the 409 for an existing name can turn into a reactivation -------------------
    static class StubFlowers extends FlowerService {
        int reactivations; Optional<FlowerSummary> result = Optional.of(new FlowerSummary("id-1", "Galaxy", "galaxy", true));
        /** สร้าง StubFlowers และเตรียมค่าที่คลาสนี้ใช้ */
        StubFlowers() { super(null); }
        /**
         * ส่งผลจาก create กลับให้ส่วนที่เรียกใช้
         *
         * @param name ชื่อที่จะนำไปใช้
         * @param uid รหัสบัญชีผู้ใช้ใน Firebase
         * @return ข้อมูลสรุปดอกไม้
         */
        @Override public FlowerSummary create(String name, String uid) { throw new ConflictException(); }
        /**
         * ส่งผลจาก reactivateInactive กลับให้ส่วนที่เรียกใช้
         *
         * @param name ชื่อที่จะนำไปใช้
         * @param uid รหัสบัญชีผู้ใช้ใน Firebase
         * @return ข้อมูลสรุปดอกไม้ ถ้าพบ หรือ Optional ว่าง
         */
        @Override public Optional<FlowerSummary> reactivateInactive(String name, String uid) { reactivations++; return result; }
    }

    /**
     * เรียก MockMvcBuilders.standaloneSetup แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param flowers ค่า flowers ชนิด StubFlowers ที่เมธอดรับมา
     * @return ค่าชนิด MockMvc
     */
    private static MockMvc mvc(StubFlowers flowers) {
        return MockMvcBuilders.standaloneSetup(new FlowerController(flowers))
                .setControllerAdvice(new ApiExceptionHandler(new ApiErrorWriter())).build();
    }

    /**
     * เรียก UsernamePasswordAuthenticationToken.authenticated แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param role บทบาทของบัญชี
     * @return ค่าชนิด UsernamePasswordAuthenticationToken
     */
    private static UsernamePasswordAuthenticationToken as(UserRole role) {
        return UsernamePasswordAuthenticationToken.authenticated(new UserProfile("uid-1", "user1", role, null, true), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }

    /** ทดสอบกรณี adminGets200AndTheReenabledFlower */
    @Test
    void adminGets200AndTheReenabledFlower() throws Exception {
        FlowerReactivationTest.StubFlowers flowers = new StubFlowers();
        mvc(flowers).perform(post("/api/v1/flowers").principal(as(UserRole.ADMIN)).contentType("application/json")
                        .content("{\"name\":\"Galaxy\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.flowerId").value("id-1")).andExpect(jsonPath("$.active").value(true));
        assertEquals(1, flowers.reactivations);
    }

    /** ทดสอบกรณี memberKeeps409AndNeverTriggersReactivation */
    @Test
    void memberKeeps409AndNeverTriggersReactivation() throws Exception {
        FlowerReactivationTest.StubFlowers flowers = new StubFlowers();
        mvc(flowers).perform(post("/api/v1/flowers").principal(as(UserRole.MEMBER)).contentType("application/json")
                        .content("{\"name\":\"Galaxy\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CONFLICT"));
        assertEquals(0, flowers.reactivations);
    }

    /** ทดสอบกรณี adminStillGets409WhenTheNameIsAlreadyActive */
    @Test
    void adminStillGets409WhenTheNameIsAlreadyActive() throws Exception {
        FlowerReactivationTest.StubFlowers flowers = new StubFlowers(); flowers.result = Optional.empty();
        mvc(flowers).perform(post("/api/v1/flowers").principal(as(UserRole.ADMIN)).contentType("application/json")
                        .content("{\"name\":\"Galaxy\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CONFLICT"));
        assertEquals(1, flowers.reactivations);
    }
}
