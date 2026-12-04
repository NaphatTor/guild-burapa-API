package com.burapa.guildseedfinder.performance.service;

import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.firebase.FirestoreDocumentIdValidator;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Strict request parsing. Unknown fields, wrong types and out-of-range values are all INVALID_REQUEST. */
final class LeaguePerformanceRequestValidator {
    /** ซ่อน constructor เพราะเป็นคลาส utility ไม่ให้สร้าง instance */
    private LeaguePerformanceRequestValidator() {}

    static final int DEFAULT_THRESHOLD = 230;
    static final int DEFAULT_RECENT_ROUNDS = 6;
    static final int MAX_ROUND_NO = 100_000;
    static final int MAX_SCORE = 10_000_000;
    static final long MAX_DONATION = 1_000_000_000_000L;
    static final int MAX_SCORE_ENTRIES = 200;
    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);

    /** {@code kind} null means "clear back to not recorded". */
    record ScoreWrite(String memberId, ScoreKind kind, Integer score) {}

    /**
     * แปลง body เป็นรอบใหม่ ต้องมีเฉพาะ roundNo กับ date
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ข้อมูลรอบการแข่งขัน
     */
    static CompetitionRound roundCreate(Map<String, Object> body) {
        fields(body, Set.of("roundNo", "date"), Set.of("roundNo", "date"));
        return new CompetitionRound(roundNo(body.get("roundNo")), date(body.get("date")));
    }

    /**
     * ดึงวันที่จาก body ที่แก้รอบ ต้องมีเฉพาะ date
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ข้อความ
     */
    static String roundPatch(Map<String, Object> body) {
        fields(body, Set.of("date"), Set.of("date"));
        return date(body.get("date"));
    }

    /**
     * แปลง entries ใน body เป็นรายการเขียนคะแนน ตรวจซ้ำ จำนวน และชนิด (CLEAR คือล้างค่า)
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return รายการค่าชนิด ScoreWrite
     */
    static List<ScoreWrite> scores(Map<String, Object> body) {
        fields(body, Set.of("entries"), Set.of("entries"));
        if (!(body.get("entries") instanceof List<?> list) || list.isEmpty() || list.size() > MAX_SCORE_ENTRIES)
            throw new InvalidRequestException();
        HashSet<String> seen = new HashSet<String>();
        ArrayList<LeaguePerformanceRequestValidator.ScoreWrite> result = new ArrayList<ScoreWrite>();
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) throw new InvalidRequestException();
            @SuppressWarnings("unchecked") Map<String, Object> entry = (Map<String, Object>) raw;
            fields(entry, Set.of("memberId", "kind", "score"), Set.of("memberId", "kind"));
            String memberId = memberId(entry.get("memberId"));
            if (!seen.add(memberId)) throw new InvalidRequestException();
            if (!(entry.get("kind") instanceof String kindText)) throw new InvalidRequestException();
            if (kindText.equals("CLEAR")) {
                if (entry.containsKey("score")) throw new InvalidRequestException();
                result.add(new ScoreWrite(memberId, null, null));
                continue;
            }
            ScoreKind kind;
            try { kind = ScoreKind.valueOf(kindText); }
            catch (IllegalArgumentException exception) { throw new InvalidRequestException(); }
            if (kind == ScoreKind.SCORE) {
                result.add(new ScoreWrite(memberId, kind, wholeNumber(entry.get("score"), 0, MAX_SCORE)));
            } else {
                if (entry.containsKey("score") && entry.get("score") != null) throw new InvalidRequestException();
                result.add(new ScoreWrite(memberId, kind, null));
            }
        }
        return List.copyOf(result);
    }

    /**
     * แปลง body เป็นยอดบริจาคสะสม ต้องมีเฉพาะ total กับ recordedOn
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ข้อมูลยอดบริจาคที่บันทึก
     */
    static DonationRecord donation(Map<String, Object> body) {
        fields(body, Set.of("total", "recordedOn"), Set.of("total", "recordedOn"));
        return new DonationRecord(longNumber(body.get("total"), 0, MAX_DONATION), date(body.get("recordedOn")));
    }

    /**
     * ดึงคะแนนเกณฑ์ผ่านจาก body เป็นจำนวนเต็มในช่วงที่กำหนด
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    static int threshold(Map<String, Object> body) {
        fields(body, Set.of("passThreshold"), Set.of("passThreshold"));
        return wholeNumber(body.get("passThreshold"), 0, MAX_SCORE);
    }

    /**
     * คืนจำนวนรอบล่าสุดที่ขอ ถ้าไม่ส่งมาใช้ค่าเริ่มต้น ถ้านอกช่วงโยน INVALID_REQUEST
     *
     * @param value ค่า value ชนิด Integer ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    static int recentRounds(Integer value) {
        if (value == null) return DEFAULT_RECENT_ROUNDS;
        if (value < 1 || value > MAX_ROUND_NO) throw new InvalidRequestException();
        return value;
    }

    /**
     * แปลงเลขรอบจาก path เป็น int ต้องเป็นตัวเลขไม่ขึ้นต้นด้วย 0 และไม่เกินค่าสูงสุด
     *
     * @param path ค่า path ชนิด String ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    static int roundNo(String path) {
        if (path == null || !path.matches("[1-9][0-9]{0,5}")) throw new InvalidRequestException();
        int value = Integer.parseInt(path);
        if (value > MAX_ROUND_NO) throw new InvalidRequestException();
        return value;
    }

    /**
     * ตรวจ memberId ว่าเป็นข้อความที่ใช้ได้ (ตัวอักษร ตัวเลข . _ -) แล้วคืนค่าเดิม
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    static String memberId(Object value) {
        if (!(value instanceof String text) || !FirestoreDocumentIdValidator.isMemberId(text)) throw new InvalidRequestException();
        return text;
    }

    /**
     * ตรวจว่าเป็นวันที่ yyyy-MM-dd ที่มีจริง แล้วคืนเป็นข้อความ
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    static String date(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        if (!text.matches("\\d{4}-\\d{2}-\\d{2}")) throw new InvalidRequestException(); // no sign, no 5-digit year
        try { return LocalDate.parse(text, ISO).toString(); }
        catch (DateTimeParseException exception) { throw new InvalidRequestException(); }
    }

    /**
     * แปลงค่าจาก JSON เป็นเลขรอบ ต้องอยู่ระหว่าง 1 ถึงค่าสูงสุด
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    private static int roundNo(Object value) { return wholeNumber(value, 1, MAX_ROUND_NO); }

    /**
     * แปลงค่าเป็นจำนวนเต็ม int ภายในช่วง min ถึง max
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @param min ค่า min ชนิด int ที่เมธอดรับมา
     * @param max ค่า max ชนิด int ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    private static int wholeNumber(Object value, int min, int max) { return (int) longNumber(value, min, max); }

    /**
     * ตรวจว่าเป็นเลขจำนวนเต็มที่อยู่ในช่วงแล้วคืนเป็น long ไม่ผ่านโยน INVALID_REQUEST
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @param min ค่า min ชนิด long ที่เมธอดรับมา
     * @param max ค่า max ชนิด long ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    private static long longNumber(Object value, long min, long max) {
        // JSON numbers arrive as Integer, Long, BigInteger or Double; only exact whole numbers in range pass.
        if (!(value instanceof Number number)) throw new InvalidRequestException();
        double asDouble = number.doubleValue();
        if (Double.isNaN(asDouble) || Double.isInfinite(asDouble) || asDouble != Math.rint(asDouble)) throw new InvalidRequestException();
        if (asDouble < min || asDouble > max) throw new InvalidRequestException();
        return number.longValue();
    }

    /**
     * ตรวจว่า body มี key เฉพาะที่อนุญาตและครบ key ที่จำเป็น
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @param allowed ค่า allowed ชนิด {@code Set<String>} ที่เมธอดรับมา
     * @param required ค่า required ชนิด {@code Set<String>} ที่เมธอดรับมา
     */
    private static void fields(Map<String, Object> body, Set<String> allowed, Set<String> required) {
        if (body == null || !allowed.containsAll(body.keySet()) || !body.keySet().containsAll(required))
            throw new InvalidRequestException();
    }
}
