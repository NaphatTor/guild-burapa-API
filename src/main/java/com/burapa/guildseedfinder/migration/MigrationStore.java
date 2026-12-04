package com.burapa.guildseedfinder.migration;

import com.google.cloud.firestore.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import com.burapa.guildseedfinder.inventory.service.GuildFlowerInventoryFirestoreSummary;
import com.google.api.core.ApiFuture;

/** Emulator-only additive importer. No deletion, Auth operation, user provisioning or metadata overwrite. */
public final class MigrationStore {
    public static final String PROJECT = "burapa-ed6dd";
    private final Firestore db;
    public record Delta(int created, int updated, int unchanged, int skipped) {}
    public record Result(Delta members, Delta flowers, Delta seeds) {}
    /**
     * รับ Firestore มาใช้งาน
     *
     * @param db ตัวเชื่อมต่อฐานข้อมูล Firestore ที่ส่งเข้าเมธอด
     */
    public MigrationStore(Firestore db) { this.db = db; }
    /**
     * ยอมรับเฉพาะ Emulator 127.0.0.1:8083 หรือ localhost:8083 ไม่เช่นนั้นโยน error
     *
     * @param host ค่า host ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String requireEmulatorHost(String host) {
        if (!"127.0.0.1:8083".equals(host) && !"localhost:8083".equals(host)) throw new IllegalArgumentException("EMULATOR_HOST_REQUIRED_8083");
        return host;
    }
    /**
     * เชื่อมต่อ Firestore Emulator ตาม host ที่ผ่านการตรวจแล้วเท่านั้น
     *
     * @param host ค่า host ชนิด String ที่เมธอดรับมา
     * @return ตัวเชื่อมต่อฐานข้อมูล Firestore
     */
    public static Firestore connect(String host) {
        return FirestoreOptions.newBuilder().setProjectId(PROJECT).setEmulatorHost(requireEmulatorHost(host)).build().getService();
    }
    /**
     * รอผล Firestore ไม่เกิน 30 วินาที
     *
     * @param future ค่า future ชนิด {@code ApiFuture<T>} ที่เมธอดรับมา
     * @return ค่าชนิด T
     */
    private static <T> T await(ApiFuture<T> future) throws Exception { return future.get(30, TimeUnit.SECONDS); }
    /**
     * อ่าน seedVersion ของสมาชิก ถ้าไม่ใช่จำนวนเต็มที่ใช้ได้โยน IllegalStateException
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @return จำนวนเต็ม
     */
    private static long version(DocumentSnapshot document) {
        Object value = document.get("seedVersion");
        if (!(value instanceof Number number) || number.longValue() < 0 || number.longValue() >= 9_007_199_254_740_991L
          || number.doubleValue() != number.longValue()) throw new IllegalStateException("INVALID_EXISTING_SEED_VERSION");
        return number.longValue();
    }
    /**
     * เทียบแผนกับข้อมูลใน Emulator โดยไม่เขียน นับรายการใหม่/เดิม และบันทึก error/warning ลงแผน
     *
     * @param plan ค่า plan ชนิด MigrationPlan ที่เมธอดรับมา
     * @return ค่าชนิด Result
     */
    public Result inspect(MigrationPlan plan) throws Exception {
        int newMembers = 0, newFlowers = 0, newSeeds = 0, oldSeeds = 0, updatedMembers = 0;
        List<QueryDocumentSnapshot> allMembers = await(db.collection("members").get()).getDocuments();
        for (MigrationPlan.Member member : plan.members.values()) {
            List<QueryDocumentSnapshot> sameName = allMembers.stream().filter(doc -> member.gameName().equals(doc.get("gameName"))).toList();
            if (sameName.size() > 1 || (!member.mapped() && sameName.stream().anyMatch(doc -> !doc.getId().equals(member.memberId()))))
                plan.error("EXISTING_MEMBER_REQUIRES_EXPLICIT_MAPPING", "members");
            DocumentReference reference = db.collection("members").document(member.memberId());
            DocumentSnapshot document = await(reference.get());
            if (!document.exists()) newMembers++;
            else {
                version(document);
                if (!(document.get("gameName") instanceof String name) || name.isBlank() || name.codePointCount(0, name.length()) > 100
                  || !(document.get("active") instanceof Boolean) || (document.get("nickname") != null && !(document.get("nickname") instanceof String)))
                    plan.error("INVALID_EXISTING_MEMBER", "members");
                if (!Objects.equals(document.get("gameName"), member.gameName()) && !member.mapped()) plan.error("MEMBER_ID_IDENTITY_CONFLICT", "members");
                if (!Objects.equals(document.get("gameName"), member.gameName()) || !Objects.equals(document.get("nickname"), member.nickname())
                  || !Objects.equals(document.get("active"), member.active())) plan.warn("EXISTING_MEMBER_METADATA_PRESERVED", "members");
            }
            List<QueryDocumentSnapshot> current = await(reference.collection("seeds").get()).getDocuments();
            HashSet<String> union = new HashSet<String>(); current.forEach(seed -> union.add(seed.getId()));
            int before = newSeeds;
            for (String id : plan.seeds.get(member.gameName())) { if (union.add(id)) newSeeds++; else oldSeeds++; }
            if (document.exists() && newSeeds > before) updatedMembers++;
            if (union.size() > 400) plan.error("EXISTING_AND_IMPORTED_SEEDS_EXCEED_400", "memberSeeds");
        }
        for (MigrationPlan.Flower flower : plan.flowers.values()) {
            DocumentSnapshot document = await(db.collection("flowers").document(flower.flowerId()).get());
            if (!document.exists()) newFlowers++;
            else {
                if (!(document.get("name") instanceof String name) || name.isBlank() || !(document.get("active") instanceof Boolean)) plan.error("INVALID_EXISTING_FLOWER", "flowers");
                if (!flower.normalizedName().equals(document.get("normalizedName"))) plan.error("FLOWER_ID_CONFLICT", "flowers");
                if (!Boolean.TRUE.equals(document.get("active")) && plan.seeds.values().stream().anyMatch(ids -> ids.contains(flower.flowerId())))
                    plan.error("INACTIVE_FLOWER_REQUIRES_REVIEW", "flowers");
            }
        }
        return new Result(new Delta(newMembers, updatedMembers, plan.members.size() - newMembers - updatedMembers, 0),
          new Delta(newFlowers, 0, plan.flowers.size() - newFlowers, 0), new Delta(newSeeds, 0, oldSeeds, 0));
    }
    /**
     * เขียนแผนลง Emulator แบบเพิ่มอย่างเดียว (สมาชิก ดอกไม้ seed ที่ยังไม่มี) หลัง inspect ผ่าน
     *
     * @param plan ค่า plan ชนิด MigrationPlan ที่เมธอดรับมา
     * @return ค่าชนิด Result
     */
    public Result apply(MigrationPlan plan) throws Exception {
        if (plan.errors() != 0) throw new IllegalArgumentException("INVALID_PLAN");
        inspect(plan);
        if (plan.errors() != 0) throw new IllegalArgumentException("EMULATOR_PREFLIGHT_FAILED");
        int memberCreated = 0, flowerCreated = 0, seedCreated = 0, seedUnchanged = 0, memberUpdated = 0;
        HashSet<String> createdIds = new HashSet<String>();
        for (MigrationPlan.Member member : plan.members.values()) {
            DocumentReference reference = db.collection("members").document(member.memberId());
            boolean created = await(db.runTransaction(tx -> {
                DocumentSnapshot existing = tx.get(reference).get();
                if (existing.exists()) {
                    version(existing);
                    if (!member.gameName().equals(existing.get("gameName")) && !member.mapped()) throw new IllegalStateException("MEMBER_ID_IDENTITY_CONFLICT");
                    return false;
                }
                HashMap<String,Object> data = new HashMap<String, Object>(); data.put("gameName", member.gameName()); data.put("nickname", member.nickname());
                data.put("active", member.active()); data.put("seedVersion", 0L); data.put("createdAt", FieldValue.serverTimestamp()); data.put("updatedAt", FieldValue.serverTimestamp());
                tx.create(reference, data); return true;
            }));
            if (created) { memberCreated++; createdIds.add(member.memberId()); }
        }
        for (MigrationPlan.Flower flower : plan.flowers.values()) {
            DocumentReference reference = db.collection("flowers").document(flower.flowerId());
            boolean created = await(db.runTransaction(tx -> {
                DocumentSnapshot existing = tx.get(reference).get();
                if (existing.exists()) {
                    if (!flower.normalizedName().equals(existing.get("normalizedName"))) throw new IllegalStateException("FLOWER_ID_CONFLICT");
                    return false;
                }
                HashMap<String,Object> data = new HashMap<String, Object>(); data.put("name", flower.name()); data.put("normalizedName", flower.normalizedName()); data.put("active", true);
                data.put("createdByUid", null); data.put("migrationSource", "legacy-export-v1");
                data.put("createdAt", FieldValue.serverTimestamp()); data.put("updatedAt", FieldValue.serverTimestamp());
                tx.create(reference, data); return true;
            }));
            if (created) flowerCreated++;
        }
        for (MigrationPlan.Member member : plan.members.values()) {
            DocumentReference reference = db.collection("members").document(member.memberId());
            int added = await(db.runTransaction(tx -> {
                DocumentSnapshot existing = tx.get(reference).get(); long version = version(existing);
                List<QueryDocumentSnapshot> current = tx.get(reference.collection("seeds")).get().getDocuments();
                HashSet<String> ids = new HashSet<String>(); current.forEach(seed -> ids.add(seed.getId()));
                ArrayList<String> missing = new ArrayList<String>();
                for (String id : plan.seeds.get(member.gameName())) if (ids.add(id)) missing.add(id);
                if (ids.size() > 400) throw new IllegalStateException("TOO_MANY_SEEDS");
                for (String id : missing) {
                    DocumentSnapshot flower = tx.get(db.collection("flowers").document(id)).get();
                    if (!Boolean.TRUE.equals(flower.get("active"))) throw new IllegalStateException("INACTIVE_FLOWER_REQUIRES_REVIEW");
                }
                for (String id : missing) tx.create(reference.collection("seeds").document(id), Map.of("flowerId", id, "createdAt", FieldValue.serverTimestamp()));
                if (!missing.isEmpty()) tx.update(reference, Map.of("seedVersion", version + 1, "updatedAt", FieldValue.serverTimestamp()));
                if (!missing.isEmpty()) GuildFlowerInventoryFirestoreSummary.markStale(tx, db); // ให้สรุปคลังถูกสร้างใหม่ในการอ่านครั้งถัดไป
                return missing.size();
            }));
            seedCreated += added; seedUnchanged += plan.seeds.get(member.gameName()).size() - added;
            if (added > 0 && !createdIds.contains(member.memberId())) memberUpdated++;
        }
        return new Result(new Delta(memberCreated, memberUpdated, plan.members.size() - memberCreated - memberUpdated, 0),
          new Delta(flowerCreated, 0, plan.flowers.size() - flowerCreated, 0), new Delta(seedCreated, 0, seedUnchanged, 0));
    }
}
