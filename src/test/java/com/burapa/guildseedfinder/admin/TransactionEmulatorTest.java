package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequests;

import com.burapa.guildseedfinder.flower.controller.FlowerController;
import com.burapa.guildseedfinder.flower.Model.FlowerName;
import com.burapa.guildseedfinder.flower.service.FlowerDao;
import com.burapa.guildseedfinder.flower.service.FlowerService;
import com.burapa.guildseedfinder.member.controller.MemberController;
import com.burapa.guildseedfinder.member.Model.SeedInventory;
import com.burapa.guildseedfinder.member.service.MemberDao;
import com.burapa.guildseedfinder.member.service.MemberService;
import com.burapa.guildseedfinder.member.service.SeedDao;
import com.burapa.guildseedfinder.member.service.SeedService;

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

/** Real Admin SDK/DAO transactions; only the fixed local Emulator Suite is allowed. No production credentials. */
@EnabledIfEnvironmentVariable(named = "RUN_TRANSACTION_EMULATOR_TEST", matches = "true")
class TransactionEmulatorTest {
    static Firestore db;
    static FirebaseApp app;
    static FirebaseAuth auth;
    static final UserProfile ADMIN = new UserProfile("transaction-fixture-admin", "fixture.admin", UserRole.ADMIN, null, true);
    static final String PROJECT = "burapa-ed6dd";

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
    static String unique() { return "transaction-" + UUID.randomUUID(); }
    static String member() throws Exception {
        String id = unique();
        db.collection("members").document(id).create(Map.of("gameName", "Synthetic transaction fixture",
                "active", true, "seedVersion", 0L)).get(10, TimeUnit.SECONDS);
        return id;
    }
    static MockMvc http() {
        return MockMvcBuilders.standaloneSetup(
                new MemberController(new MemberService(new MemberDao(db)), new SeedService(new SeedDao(db))),
                new FlowerController(new FlowerService(new FlowerDao(db))))
                .setControllerAdvice(new ApiExceptionHandler(new ApiErrorWriter())).build();
    }
    static MvcResult writeSeeds(MockMvc mvc, String member, String flower) throws Exception {
        return mvc.perform(put("/api/v1/members/" + member + "/seeds")
                .principal(UsernamePasswordAuthenticationToken.authenticated(ADMIN, null, List.of()))
                .contentType("application/json").content("{\"expectedVersion\":0,\"flowerIds\":[\"" + flower + "\"]}" )).andReturn();
    }
    static <T> List<T> concurrently(Callable<T> first, Callable<T> second) throws Exception {
        try (java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2)) {
            java.util.concurrent.CountDownLatch ready = new CountDownLatch(2); java.util.concurrent.CountDownLatch start = new CountDownLatch(1);
            java.util.ArrayList<java.util.concurrent.Future<T>> futures = new ArrayList<Future<T>>();
            for (java.util.concurrent.Callable<T> call : List.of(first, second)) futures.add(pool.submit(() -> {
                ready.countDown(); assertTrue(start.await(5, TimeUnit.SECONDS)); return call.call();
            }));
            assertTrue(ready.await(5, TimeUnit.SECONDS)); start.countDown();
            java.util.ArrayList<T> result = new ArrayList<T>();
            for (java.util.concurrent.Future<T> future : futures) result.add(future.get(45, TimeUnit.SECONDS));
            return result;
        }
    }
    @Test void simultaneousSeedsHaveOneWinnerAndJson409WithoutOverwrite() throws Exception {
        for (int round = 0; round < 3; round++) {
            String member = member(); MockMvc mvc = http(); com.burapa.guildseedfinder.flower.service.FlowerService flowers = new FlowerService(new FlowerDao(db));
            String a = flowers.create(unique(), ADMIN.uid()).flowerId(), b = flowers.create(unique(), ADMIN.uid()).flowerId();
            java.util.List<MvcResult> results = concurrently(() -> writeSeeds(mvc, member, a), () -> writeSeeds(mvc, member, b));
            assertEquals(List.of(200, 409), results.stream().map(r -> r.getResponse().getStatus()).sorted().toList());
            MvcResult rejected = results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow();
            assertTrue(rejected.getResponse().getContentAsString().contains("\"code\":\"CONFLICT\""));
            String winner = results.getFirst().getResponse().getStatus() == 200 ? a : b;
            com.burapa.guildseedfinder.member.Model.SeedInventory stored = new SeedDao(db).load(member);
            assertEquals(1, stored.seedVersion()); assertEquals(List.of(winner), stored.flowerIds());
        }
    }
    @Test void simultaneousNormalizedFlowerCreatesOneDocumentAnd201Plus409() throws Exception {
        MockMvc mvc = http(); String name = unique(), normalized = FlowerName.normalize(name);
        Callable<MvcResult> first = () -> mvc.perform(post("/api/v1/flowers").principal(() -> ADMIN.uid())
                .contentType("application/json").content("{\"name\":\"  " + name.toUpperCase(Locale.ROOT) + "  \"}")).andReturn();
        Callable<MvcResult> second = () -> mvc.perform(post("/api/v1/flowers").principal(() -> ADMIN.uid())
                .contentType("application/json").content("{\"name\":\"" + name + "\"}")).andReturn();
        java.util.List<MvcResult> results = concurrently(first, second);
        assertEquals(List.of(201, 409), results.stream().map(r -> r.getResponse().getStatus()).sorted().toList());
        assertTrue(results.stream().filter(r -> r.getResponse().getStatus() == 409).findFirst().orElseThrow()
                .getResponse().getContentAsString().contains("\"code\":\"CONFLICT\""));
        java.util.List<com.google.cloud.firestore.QueryDocumentSnapshot> documents = db.collection("flowers").whereEqualTo("normalizedName", normalized).get().get(10, TimeUnit.SECONDS).getDocuments();
        assertEquals(1, documents.size()); assertEquals(FlowerName.id(normalized), documents.getFirst().getId());
    }
    @Test void unchangedReadDoesNotExcludeLateCommitAndOldVersionCannotOverwriteIt() throws Exception {
        String member = member(); com.burapa.guildseedfinder.member.service.SeedDao dao = new SeedDao(db); com.burapa.guildseedfinder.flower.service.FlowerService flowers = new FlowerService(new FlowerDao(db));
        String a = flowers.create(unique(), ADMIN.uid()).flowerId(), b = flowers.create(unique(), ADMIN.uid()).flowerId();
        try (java.util.concurrent.ExecutorService pool = Executors.newSingleThreadExecutor()) {
            java.util.concurrent.CountDownLatch release = new CountDownLatch(1);
            // Simulate a disconnected client while its original server work is still queued.
            // The write itself is the real DAO/Firestore transaction, never a mocked future/transaction.
            java.util.concurrent.Future<com.burapa.guildseedfinder.member.Model.SeedInventory> late = pool.submit(() -> { assertTrue(release.await(10, TimeUnit.SECONDS)); return dao.save(member, 0, List.of(a)); });
            com.burapa.guildseedfinder.member.Model.SeedInventory beforeCommit = dao.load(member);
            assertEquals(0, beforeCommit.seedVersion()); assertEquals(List.of(), beforeCommit.flowerIds());
            release.countDown();
            assertEquals(1, late.get(30, TimeUnit.SECONDS).seedVersion());
            com.burapa.guildseedfinder.member.Model.SeedInventory readback = dao.load(member); assertEquals(1, readback.seedVersion()); assertEquals(List.of(a), readback.flowerIds());
            assertThrows(ConflictException.class, () -> dao.save(member, 0, List.of(b)));
            assertEquals(List.of(a), dao.load(member).flowerIds());
            dao.save(member, 1, List.of(b));
            assertEquals(2, dao.load(member).seedVersion()); assertEquals(List.of(b), dao.load(member).flowerIds());
        }
    }
    static UsernamePasswordAuthenticationToken authenticatedAs(UserRole role) {
        return UsernamePasswordAuthenticationToken.authenticated(new UserProfile("fixture-" + role, "fixture." + role.name().toLowerCase(Locale.ROOT),
                role, role == UserRole.MEMBER ? "member-fixture" : null, true), null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role.name())));
    }
    @Test void adminReactivatesDeactivatedFlowerButMemberCannotAndActiveStaysConflict() throws Exception {
        MockMvc mvc = http(); String name = unique(), id = FlowerName.id(FlowerName.normalize(name));
        assertEquals(id, new FlowerService(new FlowerDao(db)).create(name, ADMIN.uid()).flowerId());
        com.google.cloud.firestore.DocumentReference reference = db.collection("flowers").document(id);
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
    static String adminFixture() throws Exception {
        String id = unique();
        db.collection("users").document(id).create(Map.of("uid", id, "username", "fx." + id.substring(12, 30), "role", "ADMIN",
                "active", true)).get(10, TimeUnit.SECONDS);
        return id;
    }
    static String demote(AdminAccountDao dao, String uid) {
        try { dao.patch(uid, AdminRequests.accountPatch(Map.of("active", false))); return "OK"; }
        catch (ConflictException conflict) { return "CONFLICT"; }
    }
    /**
     * The last-ADMIN guard counts every active ADMIN in the database, so ADMIN accounts left by other local work
     * (for example the e2e seed) would let both demotions succeed. Park them for the duration of the test and
     * restore exactly those documents afterwards. Emulator only (enforced in connect()).
     */
    static List<String> parkOtherActiveAdmins() throws Exception {
        java.util.ArrayList<String> parked = new ArrayList<String>();
        for (com.google.cloud.firestore.QueryDocumentSnapshot document : db.collection("users").whereEqualTo("role", "ADMIN").whereEqualTo("active", true)
                .get().get(10, TimeUnit.SECONDS).getDocuments()) {
            document.getReference().update("active", false).get(10, TimeUnit.SECONDS);
            parked.add(document.getId());
        }
        return parked;
    }
    static void restoreAdmins(List<String> parked) throws Exception {
        for (String id : parked) db.collection("users").document(id).update("active", true).get(10, TimeUnit.SECONDS);
    }
    @Test void adminsDemotingEachOtherAtTheSameTimeLeaveExactlyOneActiveAdmin() throws Exception {
        java.util.List<String> parked = parkOtherActiveAdmins();
        try { demotionRounds(); } finally { restoreAdmins(parked); }
    }
    void demotionRounds() throws Exception {
        com.burapa.guildseedfinder.admin.account.service.AdminAccountDao dao = new AdminAccountDao(db);
        for (int round = 0; round < 3; round++) {
            String a = adminFixture(), b = adminFixture();
            try {
                java.util.List<String> results = concurrently(() -> demote(dao, a), () -> demote(dao, b));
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
                assertThrows(ConflictException.class, () -> dao.patch(survivor, AdminRequests.accountPatch(Map.of("active", false))));
                assertThrows(ConflictException.class, () -> dao.patch(survivor,
                        AdminRequests.accountPatch(Map.of("role", "MEMBER", "memberId", member()))));
            } finally {
                // Direct fixture cleanup keeps later cases independent; it deliberately bypasses the guard under test.
                for (String id : List.of(a, b)) db.collection("users").document(id).update("active", false).get(10, TimeUnit.SECONDS);
            }
        }
    }
    enum Pause { RESERVED, AUTH_CREATED, PROFILE_PREPARED, AUTH_ENABLED }
    @ParameterizedTest @EnumSource(Pause.class)
    void resumesProvisioningWithSameUidAndNoDuplicate(Pause pause) throws Exception {
        String username = "tx." + UUID.randomUUID().toString().replace("-", ""); String member = member();
        byte[] random = new byte[12]; new SecureRandom().nextBytes(random);
        String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        java.util.Map<String,Object> body = Map.<String, Object>of("username", username, "temporaryPassword", password, "role", "MEMBER", "memberId", member);
        com.burapa.guildseedfinder.admin.account.service.AdminAccountDao dao = new AdminAccountDao(db); com.burapa.guildseedfinder.admin.account.service.FirebaseAccountClient client = new FirebaseAccountClient(auth);
        com.burapa.guildseedfinder.admin.account.Model.PendingAccount pending = dao.reserve(AdminRequests.accountCreate(body));
        if (pause.ordinal() >= Pause.AUTH_CREATED.ordinal()) client.ensureUser(pending, password);
        if (pause.ordinal() >= Pause.PROFILE_PREPARED.ordinal()) dao.prepare(pending);
        if (pause.ordinal() >= Pause.AUTH_ENABLED.ordinal()) client.enable(pending.uid());
        com.burapa.guildseedfinder.admin.account.service.AdminAccountService service = new AdminAccountService(dao, client);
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
