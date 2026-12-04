package com.burapa.guildseedfinder.migration;

import com.burapa.guildseedfinder.flower.Model.FlowerName;
import com.google.gson.*;
import java.text.Normalizer;
import java.time.Instant;
import java.util.*;

/** Offline validation only. No Firebase client, credentials, passwords or input payloads are logged. */
public final class MigrationPlan {
    public record Issue(String severity, String code, String location) {}
    public record Member(String memberId, String gameName, String nickname, boolean active, boolean mapped) {}
    public record Flower(String flowerId, String name, String normalizedName) {}
    public final Map<String, Member> members = new LinkedHashMap<>();
    public final Map<String, Flower> flowers = new LinkedHashMap<>();
    public final Map<String, Set<String>> seeds = new LinkedHashMap<>();
    public final List<Issue> issues = new ArrayList<>();
    public final Map<String, Integer> duplicates = new LinkedHashMap<>(Map.of("members", 0, "flowers", 0, "seeds", 0));
    private final Map<String, String> legacyNames = new HashMap<>();
    private final Map<String, String> nameLegacyIds = new HashMap<>();
    private final Map<String, String> mappings;
    private final Set<String> seedSources = new HashSet<>();

    /**
     * สร้างแผนว่างพร้อมเก็บ mapping ชื่อสมาชิกเป็น memberId (เรียกผ่าน parse)
     *
     * @param mappings ค่า mappings ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     */
    private MigrationPlan(Map<String, String> mappings) { this.mappings = mappings; }
    /**
     * อ่านเอกสาร export เป็นแผน แล้วตรวจ mapping ที่ไม่รู้จัก memberId ซ้ำ และ seed เกิน 400
     *
     * @param documents ค่า documents ชนิด {@code List<JsonObject>} ที่เมธอดรับมา
     * @param mappings ค่า mappings ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     * @return ค่าชนิด MigrationPlan
     */
    public static MigrationPlan parse(List<JsonObject> documents, Map<String, String> mappings) {
        MigrationPlan plan = new MigrationPlan(mappings);
        for (int i = 0; i < documents.size(); i++) plan.readMembers(documents.get(i), "input[" + i + "]");
        for (int i = 0; i < documents.size(); i++) plan.readFlowersAndSeeds(documents.get(i), "input[" + i + "]");
        for (String key : mappings.keySet()) if (!plan.members.containsKey(key)) plan.error("UNKNOWN_MAPPING_NAME", "mappings");
        HashSet<String> ids = new HashSet<String>();
        for (MigrationPlan.Member member : plan.members.values()) if (!ids.add(member.memberId())) plan.error("MEMBER_ID_MAPPING_COLLISION", "mappings");
        for (Map.Entry<String,Set<String>> entry : plan.seeds.entrySet()) if (entry.getValue().size() > 400) plan.error("TOO_MANY_SEEDS", "memberSeeds");
        return plan;
    }
    /**
     * นับ issue ระดับ ERROR
     *
     * @return จำนวนเต็ม
     */
    public long errors() { return issues.stream().filter(issue -> issue.severity().equals("ERROR")).count(); }
    /**
     * นับ issue ระดับ WARNING
     *
     * @return จำนวนเต็ม
     */
    public long warnings() { return issues.stream().filter(issue -> issue.severity().equals("WARNING")).count(); }
    /**
     * นับจำนวน seed ทั้งหมดของทุกสมาชิก
     *
     * @return จำนวนเต็ม
     */
    public int seedCount() { return seeds.values().stream().mapToInt(Set::size).sum(); }
    /**
     * บันทึก issue ระดับ ERROR ถ้ายังไม่มี issue เดียวกัน
     *
     * @param code ค่า code ชนิด String ที่เมธอดรับมา
     * @param location ค่า location ชนิด String ที่เมธอดรับมา
     */
    public void error(String code, String location) { MigrationPlan.Issue issue = new Issue("ERROR", code, location); if (!issues.contains(issue)) issues.add(issue); }
    /**
     * บันทึก issue ระดับ WARNING ถ้ายังไม่มี issue เดียวกัน
     *
     * @param code ค่า code ชนิด String ที่เมธอดรับมา
     * @param location ค่า location ชนิด String ที่เมธอดรับมา
     */
    public void warn(String code, String location) { MigrationPlan.Issue issue = new Issue("WARNING", code, location); if (!issues.contains(issue)) issues.add(issue); }
    /**
     * นับรายการซ้ำตามชนิดและบันทึก warning DUPLICATE_ ของชนิดนั้น
     *
     * @param kind ค่า kind ชนิด String ที่เมธอดรับมา
     * @param location ค่า location ชนิด String ที่เมธอดรับมา
     */
    private void duplicate(String kind, String location) { duplicates.merge(kind, 1, Integer::sum); warn("DUPLICATE_" + kind.toUpperCase(Locale.ROOT), location); }
    /**
     * ตรวจว่า object มีเฉพาะ field ที่อนุญาต ถ้าไม่ใช่บันทึก error UNKNOWN_FIELDS
     *
     * @param object ค่า object ชนิด JsonObject ที่เมธอดรับมา
     * @param allowed ค่า allowed ชนิด {@code Set<String>} ที่เมธอดรับมา
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     */
    private void fields(JsonObject object, Set<String> allowed, String path) {
        if (!allowed.containsAll(object.keySet())) error("UNKNOWN_FIELDS", path);
    }
    /**
     * ดึง field ที่ต้องเป็น array ถ้าไม่ใช่บันทึก error แล้วคืน array ว่าง
     *
     * @param object ค่า object ชนิด JsonObject ที่เมธอดรับมา
     * @param name ชื่อที่จะนำไปใช้
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด JsonArray
     */
    private JsonArray array(JsonObject object, String name, String path) {
        if (!object.has(name) || !object.get(name).isJsonArray()) { error("EXPECTED_ARRAY", path + "/" + name); return new JsonArray(); }
        return object.getAsJsonArray(name);
    }
    /**
     * ดึง field ที่ต้องเป็น string (nullable ยอมให้เป็น null) ผิดชนิดบันทึก error คืน null
     *
     * @param object ค่า object ชนิด JsonObject ที่เมธอดรับมา
     * @param name ชื่อที่จะนำไปใช้
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @param nullable ค่า nullable ชนิด boolean ที่เมธอดรับมา
     * @return ข้อความ
     */
    private String string(JsonObject object, String name, String path, boolean nullable) {
        JsonElement value = object.get(name);
        if (nullable && (value == null || value.isJsonNull())) return null;
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) { error("EXPECTED_STRING", path + "/" + name); return null; }
        return value.getAsString();
    }
    /**
     * ดึง gameName จัดรูป (NFC ตัดช่องว่าง) ต้องไม่ว่างและไม่เกิน 100 ตัวอักษร ไม่ผ่านคืน null
     *
     * @param object ค่า object ชนิด JsonObject ที่เมธอดรับมา
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    private String gameName(JsonObject object, String path) {
        String value = string(object, "gameName", path, false);
        if (value == null) return null;
        value = Normalizer.normalize(value, Normalizer.Form.NFC);
        try { value = FlowerName.stripInvisible(value).replace((char) 0xA0, ' ').strip(); }
        catch (RuntimeException exception) { error("INVALID_GAME_NAME", path); return null; }
        if (value.isBlank() || value.codePointCount(0, value.length()) > 100) { error("INVALID_GAME_NAME", path); return null; }
        return value;
    }
    /**
     * ตรวจว่า id ใช้ได้ (ตัวอักษร ตัวเลข . _ - ยาวไม่เกิน 1500 และไม่ใช่ . หรือ ..)
     *
     * @param id ค่า id ชนิด String ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    public static boolean validId(String id) { return id != null && id.matches("[A-Za-z0-9._-]{1,1500}") && !id.equals(".") && !id.equals(".."); }
    /**
     * สร้าง memberId คงที่จากชื่อในเกม ในรูป legacy- ตามด้วย id ของชื่อ
     *
     * @param exactGameName ค่า exactGameName ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String stableMemberId(String exactGameName) { return "legacy-" + FlowerName.id(exactGameName); }
    /**
     * อ่านสมาชิกจากเอกสาร ตรวจ schema และ field จัดการสมาชิกซ้ำ รายงานปัญหา identity
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     */
    private void readMembers(JsonObject document, String path) {
        fields(document, Set.of("schemaVersion", "exportedAt", "sources", "warnings", "members", "flowers", "memberSeeds"), path);
        JsonElement version = document.get("schemaVersion");
        if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber() || !version.getAsString().equals("1")) error("UNSUPPORTED_SCHEMA_VERSION", path);
        try { Instant.parse(string(document, "exportedAt", path, false)); } catch (Exception error) { error("INVALID_EXPORTED_AT", path); }
        if (document.has("warnings") && document.get("warnings").isJsonArray() && !document.getAsJsonArray("warnings").isEmpty()) warn("EXPORT_PREPARATION_WARNINGS_REVIEW_SOURCE", path);
        int index = 0;
        for (JsonElement row : array(document, "members", path)) {
            String pointer = path + "/members[" + index++ + "]";
            if (!row.isJsonObject()) { error("EXPECTED_OBJECT", pointer); continue; }
            JsonObject object = row.getAsJsonObject(); fields(object, Set.of("legacyId", "gameName", "nickname", "active"), pointer);
            String name = gameName(object, pointer), legacy = string(object, "legacyId", pointer, false);
            String nickname = string(object, "nickname", pointer, true);
            if (nickname != null) { nickname = nickname.strip(); if (nickname.codePointCount(0, nickname.length()) > 100) error("INVALID_NICKNAME", pointer); if (nickname.isEmpty()) nickname = null; }
            JsonElement flag = object.get("active");
            if (flag == null || !flag.isJsonPrimitive() || !flag.getAsJsonPrimitive().isBoolean()) { error("EXPECTED_BOOLEAN_ACTIVE", pointer); continue; }
            if (name == null || legacy == null || legacy.isBlank()) { error("INVALID_MEMBER_IDENTITY", pointer); continue; }
            String id = mappings.getOrDefault(name, stableMemberId(name));
            if (!validId(id)) { error("INVALID_MEMBER_MAPPING", pointer); continue; }
            MigrationPlan.Member member = new Member(id, name, nickname, flag.getAsBoolean(), mappings.containsKey(name));
            MigrationPlan.Member previous = members.putIfAbsent(name, member);
            if (previous != null) {
                duplicate("members", pointer);
                if (!Objects.equals(previous.nickname(), nickname) || previous.active() != member.active()) error("MEMBER_METADATA_CONFLICT", pointer);
            }
            String previousName = legacyNames.putIfAbsent(legacy, name);
            if (previousName != null && !previousName.equals(name)) warn("LEGACY_ID_REUSED_NAMES_KEEP_DISTINCT_IDS", pointer);
            String previousLegacy = nameLegacyIds.putIfAbsent(name, legacy);
            if (previousLegacy != null && !previousLegacy.equals(legacy) && !mappings.containsKey(name)) error("MEMBER_IDENTITY_REQUIRES_REVIEW", pointer);
            seeds.putIfAbsent(name, new LinkedHashSet<>());
        }
    }
    /**
     * ตรวจชื่อดอกไม้ เพิ่มเข้าแคตตาล็อกถ้ายังไม่มี คืน flowerId (ผิดรูปแบบคืน null)
     *
     * @param value ค่า value ชนิด JsonElement ที่เมธอดรับมา
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @param fromSeeds ค่า fromSeeds ชนิด boolean ที่เมธอดรับมา
     * @return ข้อความ
     */
    private String flower(JsonElement value, String path, boolean fromSeeds) {
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) { error("EXPECTED_FLOWER_NAME", path); return null; }
        String raw = value.getAsString(), normalized;
        try { normalized = FlowerName.normalize(raw); } catch (RuntimeException exception) { error("INVALID_FLOWER_NAME", path); return null; }
        String clean = FlowerName.display(raw);
        String id = FlowerName.id(normalized);
        if (flowers.containsKey(id)) { if (!fromSeeds) duplicate("flowers", path); }
        else { flowers.put(id, new Flower(id, clean, normalized)); if (fromSeeds) warn("SEED_FLOWER_ADDED_TO_CATALOG", path); }
        return id;
    }
    /**
     * อ่านดอกไม้และ seed ของสมาชิกแต่ละคน รวมเป็นชุด รายงานเจ้าของที่ไม่รู้จักหรือชุดไม่ตรงกัน
     *
     * @param document เอกสารที่ใช้เป็นข้อมูลต้นทาง
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     */
    private void readFlowersAndSeeds(JsonObject document, String path) {
        int index = 0;
        for (JsonElement name : array(document, "flowers", path)) flower(name, path + "/flowers[" + index++ + "]", false);
        index = 0;
        for (JsonElement row : array(document, "memberSeeds", path)) {
            String pointer = path + "/memberSeeds[" + index++ + "]";
            if (!row.isJsonObject()) { error("EXPECTED_OBJECT", pointer); continue; }
            JsonObject object = row.getAsJsonObject(); fields(object, Set.of("gameName", "flowerNames"), pointer);
            String name = gameName(object, pointer);
            if (!members.containsKey(name)) { error("UNKNOWN_SEED_OWNER", pointer); continue; }
            LinkedHashSet<String> current = new LinkedHashSet<String>(); int flowerIndex = 0;
            for (JsonElement value : array(object, "flowerNames", pointer)) {
                String id = flower(value, pointer + "/flowerNames[" + flowerIndex++ + "]", true);
                if (id != null && !current.add(id)) duplicate("seeds", pointer);
            }
            if (!seedSources.add(name) && !seeds.get(name).equals(current)) warn("DIFFERENT_SEED_SETS_UNIONED", pointer);
            for (String id : current) if (!seeds.get(name).add(id)) duplicate("seeds", pointer);
        }
    }
}
