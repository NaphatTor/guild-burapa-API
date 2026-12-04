package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;

import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.flower.Model.FlowerName;
import com.burapa.guildseedfinder.flower.service.FlowerDao;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.member.Model.MemberFlowerInventory;
import com.burapa.guildseedfinder.member.service.MemberDao;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryFirestoreDao;
import com.burapa.guildseedfinder.member.service.MemberFlowerInventoryService;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.*;
import com.google.auth.oauth2.AccessToken;
import com.google.auth.oauth2.GoogleCredentials;
import com.google.cloud.firestore.*;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.auth.FirebaseAuth;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Real Admin SDK/DAO transactions; only the fixed local Emulator Suite is allowed. No production credentials. */
@EnabledIfEnvironmentVariable(named = "RUN_TRANSACTION_EMULATOR_TEST", matches = "true")
class TransactionEmulatorTest {
    static Firestore db;
    static FirebaseApp app;
    static FirebaseAuth auth;
    static final UserProfile ADMIN = new UserProfile("transaction-fixture-admin", "fixture.admin", UserRole.ADMIN, null, true);
    static final String PROJECT = "burapa-ed6dd";

    /**
     * ตรวจว่ามีหรือใช้ได้ค่าในส่วน Target
     *
     * @param firestore ตัวเชื่อมต่อฐานข้อมูล Firestore
     * @param authentication ข้อมูลยืนยันตัวตนที่ Spring เตรียมให้
     * @param credential ค่า credential ชนิด String ที่เมธอดรับมา
     */
    static void requireTarget(String firestore, String authentication, String credential) {
        if (!"127.0.0.1:8083".equals(firestore) || !"127.0.0.1:9098".equals(authentication)
                || (credential != null && !credential.isBlank()))
            throw new IllegalStateException("Transaction tests require exact loopback emulators and no external credential");
    }
    @BeforeAll static void connect() {
        requireTarget(System.getenv("FIRESTORE_EMULATOR_HOST"), System.getenv("FIREBASE_AUTH_EMULATOR_HOST"),
                System.getenv("GOOGLE_APPLICATION_CREDENTIALS"));
        // Explicit emulator transport prevents ADC discovery or production fallback.
        db = FirestoreOptions.newBuilder().setProjectId(PROJECT).setEmulatorHost("127.0.0.1:8083").build().getService();
        app = FirebaseApp.initializeApp(FirebaseOptions.builder().setProjectId(PROJECT)
                .setCredentials(GoogleCredentials.create(new AccessToken("emulator-only", null))).build(), "transaction-tests");
        auth = FirebaseAuth.getInstance(app);
    }
    @AfterAll static void close() throws Exception {
        if (db != null) db.close();
        if (app != null) app.delete();
    }
    /**
     * ส่งผลจาก unique กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    static String unique() { return "transaction-" + UUID.randomUUID(); }
    /**
     * ส่งผลจาก member กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    static String member() throws Exception {
        String id = unique();
        db.collection("members").document(id).create(Map.of("gameName", "Synthetic transaction fixture",
                "active", true, "seedVersion", 0L)).get(10, TimeUnit.SECONDS);
        return id;
    }
    /**
     * เรียก MockMvcBuilders.standaloneSetup แล้วส่งผลกลับให้ผู้เรียก
     *
     * @return ค่าชนิด MockMvc
     */
    static MockMvc http() {
        return MockMvcBuilders.standaloneSetup(
                new MemberController(new MemberService(new MemberDao(db)), new MemberFlowerInventoryService(new MemberFlowerInventoryFirestoreDao(db))),
                new FlowerController(new FlowerService(new FlowerDao(db))))
                .setControllerAdvice(new ApiExceptionHandler(new ApiErrorWriter())).build();
    }
    /**
     * เรียก mvc.perform แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param mvc ค่า mvc ชนิด MockMvc ที่เมธอดรับมา
     * @param member ค่า member ชนิด String ที่เมธอดรับมา
     * @param flower ค่า flower ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด MvcResult
     */
    static MvcResult writeSeeds(MockMvc mvc, String member, String flower) throws Exception {
        return mvc.perform(put("/api/v1/members/" + member + "/seeds")
                .principal(UsernamePasswordAuthenticationToken.authenticated(ADMIN, null, List.of()))
                .contentType("application/json").content("{\"expectedVersion\":0,\"flowerIds\":[\"" + flower + "\"]}" )).andReturn();
    }
    /**
     * เรียก call.call แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param first ค่า first ชนิด {@code Callable<T>} ที่เมธอดรับมา
     * @param second ค่า second ชนิด {@code Callable<T>} ที่เมธอดรับมา
     * @return รายการค่าชนิด T
     */
    static <T> List<T> concurrently(Callable<T> first, Callable<T> second) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            CountDownLatch ready = new CountDownLatch(2); CountDownLatch start = new CountDownLatch(1);
            ArrayList<Future<T>> futures = new ArrayList<Future<T>>();
            for (Callable<T> call : List.of(first, second)) futures.add(pool.submit(() -> {
                ready.countDown(); assertTrue(start.await(5, TimeUnit.SECONDS)); return call.call();
            }));
            assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown();
            ArrayList<T> result = new ArrayList<T>();
            for (Future<T> future : futures) result.add(future.get(45, TimeUnit.SECONDS));
            return result;
        }
    }
    /** ทดสอบกรณี simultaneousSeedsHaveOneWinnerAndJson409WithoutOverwrite */
    @Test void simultaneousSeedsHaveOneWinnerAndJson409WithoutOverwrite() throws Exception {
        for (int round = 0; round < 3; round++) {
            String member = member(); MockMvc mvc = http(); FlowerService flowers = new FlowerService(new FlowerDao(db));
            String a = flowers.create(unique(), ADMIN.uid()).flowerId(), b = flowers.create(unique(), ADMIN.uid()).flowerId();
            List<MvcResult> results = concurrently(() -> writeSeeds(mvc, member, a), () -> writeSeeds(mvc, member, b));
            assertEquals(List.of(200, 409), results.stream().map(r -> r.getResponse().getStatus()).sorted().toList());
            MvcResult rejected = results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
            assertTrue(rejected.getResponse().getContentAsString().contains("\"code\":\"CONFLICT\""));
            String winner = results.getFirst().getResponse().getStatus() == 200 ? a : b;
            MemberFlowerInventory stored = new MemberFlowerInventoryFirestoreDao(db).load(member);
            assertEquals(1, stored.seedVersion()); assertEquals(List.of(winner), stored.flowerIds());
        }
    }
    /** ทดสอบกรณี simultaneousNormalizedFlowerCreatesOneDocumentAnd201Plus409 */
    @Test void simultaneousNormalizedFlowerCreatesOneDocumentAnd201Plus409() throws Exception {
        MockMvc mvc = http(); String name = unique(), normalized = FlowerName.normalize(name);
        Callable<MvcResult> first = () -> mvc.perform(post("/api/v1/flowers").principal(() -> ADMIN.uid())
                .contentType("application/json").content("{\"name\":\"  " + name.toUpperCase(Locale.ROOT) + "  \"}")).andReturn();
        Callable<MvcResult> second = () -> mvc.perform(post("/api/v1/flowers").principal(() -> ADMIN.uid())
                .contentType("application/json").content("{\"name\":\"" + name + "\"}")).andReturn();
        List<MvcResult> results = concurrently(first, second);
        assertEquals(List.of(201, 409), results.stream().map(r -> r.getResponse().getStatus()).sorted().toList());
        assertTrue(results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow()
                .getResponse().getContentAsString().contains("\"code\":\"CONFLICT\""));
        List<QueryDocumentSnapshot> documents = db.collection("flowers").whereEqualTo("normalizedName", normalized).get().get(10, TimeUnit.SECONDS).getDocuments();
        assertEquals(1, documents.size()); assertEquals(FlowerName.id(normalized), documents.getFirst().getId());
    }
    /** ทดสอบกรณี unchangedReadDoesNotExcludeLateCommitAndOldVersionCannotOverwriteIt */
    @Test void unchangedReadDoesNotExcludeLateCommitAndOldVersionCannotOverwriteIt() throws Exception {
        String member = member(); MemberFlowerInventoryFirestoreDao dao = new MemberFlowerInventoryFirestoreDao(db); FlowerService flowers = new FlowerService(new FlowerDao(db));
        String a = flowers.create(unique(), ADMIN.uid()).flowerId(), b = flowers.create(unique(), ADMIN.uid()).flowerId();
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            CountDownLatch release = new CountDownLatch(1);
            // Simulate a disconnected client while its original server work is still queued.
            // The write itself is the real DAO/Firestore transaction, never a mocked future/transaction.
            Future<MemberFlowerInventory> late = pool.submit(() -> { assertTrue(release.await(10, TimeUnit.SECONDS)); return dao.save(member, 0, List.of(a)); });
            MemberFlowerInventory beforeCommit = dao.load(member);
            assertEquals(0, beforeCommit.seedVersion()); assertEquals(List.of(), beforeCommit.flowerIds());
            release.countDown();
            assertEquals(1, late.get(30, TimeUnit.SECONDS).seedVersion());
            MemberFlowerInventory readback = dao.load(member); assertEquals(1, readback.seedVersion()); assertEquals(List.of(a), readback.flowerIds());
            assertThrows(ConflictException.class, () -> dao.save(member, 0, List.of(b)));
            assertEquals(List.of(a), dao.load(member).flowerIds());
            dao.save(member, 1, List.of(b));
            assertEquals(2, dao.load(member).seedVersion()); assertEquals(List.of(b), dao.load(member).flowerIds());
        }
    }
    /**
     * เรียก UsernamePasswordAuthenticationToken.authenticated แล้วส่งผลกลับให้ผู้เรียก
     *
     * @param role บทบาทของบัญชี
     * @return ค่าชนิด UsernamePasswordAuthenticationToken
     */
    static UsernamePasswordAuthenticationToken authenticatedAs(UserRole role) {
        return UsernamePasswordAuthenticationToken.authenticated(new UserProfile("fixture-" + role, "fixture." + role.name().toLowerCase(Locale.ROOT),
                role, role == UserRole.MEMBER ? "member-fixture" : null, true), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name())));
    }
    /** ทดสอบกรณี adminReactivatesDeactivatedFlowerButMemberCannotAndActiveStaysConflict */
    @Test void adminReactivatesDeactivatedFlowerButMemberCannotAndActiveStaysConflict() throws Exception {
        MockMvc mvc = http(); String name = unique(), id = FlowerName.id(FlowerName.normalize(name));
        assertEquals(id, new FlowerService(new FlowerDao(db)).create(name, ADMIN.uid()).flowerId());
        DocumentReference reference = db.collection("flowers").document(id);
        reference.update("active", false).get(10, TimeUnit.SECONDS);
        String body = "{\"name\":\"" + name + "\"}";
        MvcResult asMember = mvc.perform(post("/api/v1/flowers").principal(authenticatedAs(UserRole.MEMBER))
                .contentType("application/json").content(body)).andReturn();
        assertEquals(409, asMember.getResponse().getStatus());
        assertEquals(Boolean.FALSE, reference.get().get(10, TimeUnit.SECONDS).getBoolean("active"));
        MvcResult asAdmin = mvc.perform(post("/api/v1/flowers").principal(authenticatedAs(UserRole.ADMIN))
                .contentType("application/json").content(body)).andReturn();
        assertEquals(200, asAdmin.getResponse().getStatus());
        assertTrue(asAdmin.getResponse().getContentAsString().contains(id));
        assertEquals(Boolean.TRUE, reference.get().get(10, TimeUnit.SECONDS).getBoolean("active"));
        assertEquals(1, db.collection("flowers").whereEqualTo("normalizedName", FlowerName.normalize(name)).get().get(10, TimeUnit.SECONDS).size());
        MvcResult again = mvc.perform(post("/api/v1/flowers").principal(authenticatedAs(UserRole.ADMIN))
                .contentType("application/json").content(body)).andReturn();
        assertEquals(409, again.getResponse().getStatus());
    }
    /**
     * ส่งผลจาก adminFixture กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อความ
     */
    static String adminFixture() throws Exception {
        String id = unique();
        db.collection("users").document(id).create(Map.of("uid", id, "username", "fx." + id.substring(12, 30), "role", "ADMIN",
                "active", true)).get(10, TimeUnit.SECONDS);
        return id;
    }
    /**
     * ส่งผลจาก demote กลับให้ส่วนที่เรียกใช้
     *
     * @param dao ตัวช่วย AdminAccountDao ที่เมธอดนี้เรียกใช้
     * @param uid รหัสบัญชีผู้ใช้ใน Firebase
     * @return ข้อความ
     */
    static String demote(AdminAccountDao dao, String uid) {
        try { dao.patch(uid, AdminRequestValidator.accountPatch(Map.of("active", false))); return "OK"; }
        catch (ConflictException conflict) { return "CONFLICT"; }
    }
    /**
     * The last-ADMIN guard counts every active ADMIN in the database, so ADMIN accounts left by other local work
     * (for example the e2e seed) would let both demotions succeed. Park them for the duration of the test and
     * restore exactly those documents afterwards. Emulator only (enforced in connect()).
     * @return รายการข้อความ
     */
    static List<String> parkOtherActiveAdmins() throws Exception {
        ArrayList<String> parked = new ArrayList<String>();
        for (QueryDocumentSnapshot document : db.collection("users").whereEqualTo("role", "ADMIN").whereEqualTo("active", true)
                .get().get(10, TimeUnit.SECONDS).getDocuments()) {
            document.getReference().update("active", false).get(10, TimeUnit.SECONDS);
            parked.add(document.getId());
        }
        return parked;
    }
    /**
     * จัดการงานใน restoreAdmins
     *
     * @param parked ข้อมูล parked ชนิด {@code List<String>}
     */
    static void restoreAdmins(List<String> parked) throws Exception {
        for (String id : parked) db.collection("users").document(id).update("active", true).get(10, TimeUnit.SECONDS);
    }
    /** ทดสอบกรณี adminsDemotingEachOtherAtTheSameTimeLeaveExactlyOneActiveAdmin */
    @Test void adminsDemotingEachOtherAtTheSameTimeLeaveExactlyOneActiveAdmin() throws Exception {
        List<String> parked = parkOtherActiveAdmins();
        try { demotionRounds(); } finally { restoreAdmins(parked); }
    }
    /** เรียก Boolean.TRUE.equals แล้วส่งผลกลับให้ผู้เรียก */
    void demotionRounds() throws Exception {
        AdminAccountDao dao = new AdminAccountDao(db);
        for (int round = 0; round < 3; round++) {
            String a = adminFixture(), b = adminFixture();
            try {
                List<String> results = concurrently(() -> demote(dao, a), () -> demote(dao, b));
                assertEquals(List.of("CONFLICT", "OK"), results.stream().sorted().toList());
                long active = Stream.of(a, b).filter(id -> {
                    try { return Boolean.TRUE.equals(db.collection("users").document(id).get().get(10, TimeUnit.SECONDS).getBoolean("active")); }
                    catch (Exception exception) { throw new IllegalStateException(exception); }
                }).count();
                assertEquals(1, active);
                String survivor = Stream.of(a, b).filter(id -> {
                    try { return Boolean.TRUE.equals(db.collection("users").document(id).get().get(10, TimeUnit.SECONDS).getBoolean("active")); }
                    catch (Exception exception) { throw new IllegalStateException(exception); }
                }).findFirst().orElseThrow();
                assertThrows(ConflictException.class, () -> dao.patch(survivor, AdminRequestValidator.accountPatch(Map.of("active", false))));
                assertThrows(ConflictException.class, () -> dao.patch(survivor,
                        AdminRequestValidator.accountPatch(Map.of("role", "MEMBER", "memberId", member()))));
            } finally {
                // Direct fixture cleanup keeps later cases independent; it deliberately bypasses the guard under test.
                for (String id : List.of(a, b)) db.collection("users").document(id).update("active", false).get(10, TimeUnit.SECONDS);
            }
        }
    }
    enum Pause { RESERVED, AUTH_CREATED, PROFILE_PREPARED, AUTH_ENABLED }
    /**
     * ทดสอบกรณี resumesProvisioningWithSameUidAndNoDuplicate
     *
     * @param pause ค่า pause ชนิด Pause ที่เมธอดรับมา
     */
    @ParameterizedTest @EnumSource(Pause.class)
    void resumesProvisioningWithSameUidAndNoDuplicate(Pause pause) throws Exception {
        String username = "tx." + UUID.randomUUID().toString().replace("-", ""); String member = member();
        byte[] random = new byte[12]; new SecureRandom().nextBytes(random);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Map<String,Object> body = Map.<String, Object>of("username", username, "temporaryPassword", password, "role", "MEMBER", "memberId", member);
        AdminAccountDao dao = new AdminAccountDao(db); FirebaseAccountClient client = new FirebaseAccountClient(auth);
        PendingAccount pending = dao.reserve(AdminRequestValidator.accountCreate(body));
        if (pause.ordinal() >= Pause.AUTH_CREATED.ordinal()) client.ensureUser(pending, password);
        if (pause.ordinal() >= Pause.PROFILE_PREPARED.ordinal()) dao.prepare(pending);
        if (pause.ordinal() >= Pause.AUTH_ENABLED.ordinal()) client.enable(pending.uid());
        AdminAccountService service = new AdminAccountService(dao, client);
        UserProfile profile = service.create(ADMIN, body);
        assertEquals(pending.uid(), profile.uid()); assertTrue(profile.active());
        assertEquals(pending.uid(), auth.getUserByEmail(pending.internalEmail()).getUid());
        assertFalse(auth.getUser(pending.uid()).isDisabled());
        assertEquals(1, db.collection("users").whereEqualTo("username", username).get().get(10, TimeUnit.SECONDS).size());
        assertEquals("ACTIVE", db.collection("usernames").document(username).get().get(10, TimeUnit.SECONDS).getString("state"));
        assertFalse(db.collection("users").document(pending.uid()).get().get(10, TimeUnit.SECONDS).getBoolean("provisioning"));
        assertThrows(ConflictException.class, () -> service.create(ADMIN, body));
        assertEquals(pending.uid(), auth.getUserByEmail(pending.internalEmail()).getUid());
    }
}
