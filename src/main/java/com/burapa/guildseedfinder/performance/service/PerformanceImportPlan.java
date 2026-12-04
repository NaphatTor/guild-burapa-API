package com.burapa.guildseedfinder.performance.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.performance.Model.CompetitionRound;
import com.burapa.guildseedfinder.performance.Model.DonationRecord;
import com.burapa.guildseedfinder.performance.Model.ScoreKind;

/**
 * Turns CSV exports of the guild sheet ("Master" and "บริจาค") into rounds,
 * scores and donation snapshots.
 * Pure parsing: no Firestore access. Members are matched only through the
 * explicit mapping a person confirmed;
 * similar names are never matched automatically, and members who left are
 * skipped.
 */
public final class PerformanceImportPlan {
    public record Issue(String severity, String code, String where) {
    }

    public final Map<Integer, CompetitionRound> rounds = new TreeMap<>();
    public final Map<Integer, List<LeaguePerformanceRequestValidator.ScoreWrite>> scores = new TreeMap<>();
    public final Map<String, List<DonationRecord>> donations = new LinkedHashMap<>();
    public final List<String> importedNames = new ArrayList<>();
    public final List<String> skippedDeparted = new ArrayList<>();
    public final List<String> skippedByMapping = new ArrayList<>();
    public final List<Issue> issues = new ArrayList<>();
    public Integer sheetThreshold;
    private final Set<String> masterNames = new HashSet<>();
    private final Map<String, String> masterStatus = new HashMap<>();
    private final Set<String> ignoredDonationColumns = new HashSet<>();

    static final String NAME_HEADER = "ชื่อสมาชิกปัจจุบัน";
    static final String STATUS_HEADER = "สถานะ";
    static final String THRESHOLD_LABEL = "เกณฑ์คะแนนขั้นต่ำต่อรอบ";
    private static final Pattern ROUND_HEADER = Pattern.compile("^คะแนน\\s*รอบ\\s*(\\d{1,6})$");
    private static final Pattern THAI_DATE = Pattern.compile("^(\\d{1,2})\\s*-\\s*([ก-๙.]+)\\s*-\\s*(\\d{2}|\\d{4})$");
    private static final Map<String, Integer> THAI_MONTHS = Map.ofEntries(
            Map.entry("ม.ค.", 1), Map.entry("ก.พ.", 2), Map.entry("มี.ค.", 3), Map.entry("เม.ย.", 4),
            Map.entry("พ.ค.", 5),
            Map.entry("มิ.ย.", 6), Map.entry("ก.ค.", 7), Map.entry("ส.ค.", 8), Map.entry("ก.ย.", 9),
            Map.entry("ต.ค.", 10),
            Map.entry("พ.ย.", 11), Map.entry("ธ.ค.", 12));

    /**
     * Explicit, human-confirmed inputs. A null memberId means "do not import this
     * sheet name".
     */
    public record Mapping(Map<String, String> members, Map<String, String> donationColumns) {
    }

    /**
     * นับจำนวน issue ที่มีระดับเป็น error
     *
     * @return จำนวนเต็ม
     */
    public int errors() {
        return (int) issues.stream().filter(issue -> issue.severity().equals("error")).count();
    }

    /**
     * นับจำนวนรายการคะแนนทั้งหมดในแผน
     *
     * @return จำนวนเต็ม
     */
    public int scoreCount() {
        return scores.values().stream().mapToInt(List::size).sum();
    }

    /**
     * นับจำนวน snapshot ยอดบริจาคทั้งหมดในแผน
     *
     * @return จำนวนเต็ม
     */
    public int donationCount() {
        return donations.values().stream().mapToInt(List::size).sum();
    }

    /**
     * อ่าน CSV Master และ CSV บริจาค (ถ้ามี) ตาม mapping แล้วสร้างแผน import
     * พร้อมรายการ issue
     * @param masterCsv ค่า masterCsv ชนิด String ที่เมธอดรับมา
     * @param donationCsv ค่า donationCsv ชนิด String ที่เมธอดรับมา
     * @param mapping ค่า mapping ชนิด Mapping ที่เมธอดรับมา
     * @return ค่าชนิด PerformanceImportPlan
     */
    public static PerformanceImportPlan parse(String masterCsv, String donationCsv, Mapping mapping) {
        PerformanceImportPlan plan = new PerformanceImportPlan();
        LinkedHashMap<String, String> members = new LinkedHashMap<String, String>();
        mapping.members().forEach((name, id) -> members.put(normalize(name), id));
        LinkedHashMap<String, String> donationColumns = new LinkedHashMap<String, String>();
        mapping.donationColumns().forEach((header, date) -> donationColumns.put(normalize(header), date));
        // A column mapped to null is skipped on purpose; any other value must be a real
        // date.
        donationColumns.forEach((header, date) -> {
            if (date == null) {
                plan.ignoredDonationColumns.add(header);
                return;
            }
            try {
                LeaguePerformanceRequestValidator.date(date);
            } catch (InvalidRequestException exception) {
                plan.error("INVALID_DONATION_DATE", header);
            }
        });
        HashSet<String> usedIds = new HashSet<String>();
        members.forEach((name, id) -> {
            if (id == null)
                return;
            try {
                LeaguePerformanceRequestValidator.memberId(id);
            } catch (InvalidRequestException exception) {
                plan.error("INVALID_MEMBER_ID", name);
            }
            if (!usedIds.add(id))
                plan.error("MEMBER_ID_MAPPED_TWICE", name);
        });
        plan.readMaster(Csv.parse(masterCsv), members, donationColumns);
        if (donationCsv != null)
            plan.readDonations(Csv.parse(donationCsv), members, donationColumns);
        return plan;
    }

    /**
     * อ่านตาราง Master: เกณฑ์ขั้นต่ำ รอบและวันที่ คะแนนรายคน
     * และยอดบริจาคในคอลัมน์ของ Master
     * @param rows ค่า rows ชนิด {@code List<List<String>>} ที่เมธอดรับมา
     * @param members ค่า members ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     * @param donationColumns ค่า donationColumns ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     */
    private void readMaster(List<List<String>> rows, Map<String, String> members, Map<String, String> donationColumns) {
        int headerIndex = headerRow(rows);
        if (headerIndex < 0) {
            error("MASTER_HEADER_NOT_FOUND", "Master");
            return;
        }
        List<String> header = rows.get(headerIndex);
        List<String> dates = headerIndex > 0 ? rows.get(headerIndex - 1) : List.of();
        for (int r = 0; r < headerIndex; r++) {
            List<String> row = rows.get(r);
            for (int c = 0; c < row.size(); c++)
                if (normalize(row.get(c)).equals(THRESHOLD_LABEL)) {
                    // The value sits in the first filled cell to the right of the label (merged
                    // cells export as blanks).
                    for (int v = c + 1; v < row.size(); v++) {
                        String value = normalize(row.get(v)).replace(",", "");
                        if (value.isEmpty())
                            continue;
                        if (value.matches("\\d{1,8}"))
                            sheetThreshold = Integer.parseInt(value);
                        break;
                    }
                }
        }
        int nameColumn = header.indexOf(NAME_HEADER), statusColumn = header.indexOf(STATUS_HEADER);
        LinkedHashMap<Integer, Integer> roundColumns = new LinkedHashMap<Integer, Integer>();
        for (int c = 0; c < header.size(); c++) {
            Matcher matcher = ROUND_HEADER.matcher(header.get(c));
            if (!matcher.matches())
                continue;
            int headerRound = Integer.parseInt(matcher.group(1));
            if (roundColumns.containsValue(headerRound))
                error("DUPLICATE_ROUND_COLUMN", "รอบ " + headerRound);
            else
                roundColumns.put(c, headerRound);
        }
        Map<Integer, String> masterDonationColumns = donationColumnIndexes(header, donationColumns);
        // A round becomes part of the import only when its column has a date or at
        // least one value.
        for (Map.Entry<Integer, Integer> entry : roundColumns.entrySet()) {
            int column = entry.getKey(), roundNo = entry.getValue();
            String rawDate = column < dates.size() ? normalize(dates.get(column)) : "";
            boolean hasValue = false;
            for (int r = headerIndex + 1; r < rows.size(); r++)
                if (column < rows.get(r).size() && !normalize(rows.get(r).get(column)).isEmpty())
                    hasValue = true;
            if (rawDate.isEmpty() && !hasValue)
                continue;
            // ฝั่งอ่าน (GuildLeaguePerformanceFirestoreDao.round) รับเลขรอบ 1 ถึง MAX_ROUND_NO เท่านั้น
            // เขียนเกินช่วงแล้ว endpoint จะตอบ 503 ทั้งชุด
            if (roundNo < 1 || roundNo > LeaguePerformanceRequestValidator.MAX_ROUND_NO) {
                error("ROUND_NO_OUT_OF_RANGE", "รอบ " + roundNo);
                continue;
            }
            String date = sheetDate(rawDate);
            if (date == null) {
                error("ROUND_DATE_UNREADABLE", "รอบ " + roundNo);
                continue;
            }
            rounds.put(roundNo, new CompetitionRound(roundNo, date));
        }
        HashSet<String> seen = new HashSet<String>();
        for (int r = headerIndex + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String name = nameColumn < row.size() ? normalize(row.get(nameColumn)) : "";
            // The member table ends at its first blank name; the status summary below it is
            // not member data.
            if (name.isEmpty()) {
                if (!seen.isEmpty())
                    break;
                continue;
            }
            if (!seen.add(name)) {
                error("DUPLICATE_SHEET_NAME", name);
                continue;
            }
            masterNames.add(name);
            String status = statusColumn >= 0 && statusColumn < row.size() ? normalize(row.get(statusColumn)) : "";
            masterStatus.put(name, status);
            String memberId = target(name, status, members);
            if (memberId == null)
                continue;
            importedNames.add(name);
            for (Map.Entry<Integer, Integer> entry : roundColumns.entrySet()) {
                if (!rounds.containsKey(entry.getValue()))
                    continue;
                String cell = entry.getKey() < row.size() ? normalize(row.get(entry.getKey())) : "";
                LeaguePerformanceRequestValidator.ScoreWrite write = scoreCell(memberId, cell);
                if (write == INVALID)
                    error("SCORE_CELL_UNREADABLE", name + " รอบ " + entry.getValue());
                else if (write != null)
                    scores.computeIfAbsent(entry.getValue(), key -> new ArrayList<>()).add(write);
            }
            addDonations(memberId, name, row, masterDonationColumns);
        }
    }

    /**
     * อ่านตารางบริจาค: จับคู่ชื่อกับ Master แล้วเก็บยอดบริจาคแต่ละคอลัมน์
     * ชื่อที่ไม่อยู่ใน Master แค่เตือน
     * @param rows ค่า rows ชนิด {@code List<List<String>>} ที่เมธอดรับมา
     * @param members ค่า members ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     * @param donationColumns ค่า donationColumns ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     */
    private void readDonations(List<List<String>> rows, Map<String, String> members,
            Map<String, String> donationColumns) {
        int headerIndex = headerRow(rows);
        if (headerIndex < 0) {
            error("DONATION_HEADER_NOT_FOUND", "บริจาค");
            return;
        }
        List<String> header = rows.get(headerIndex);
        int nameColumn = header.indexOf(NAME_HEADER), statusColumn = header.indexOf(STATUS_HEADER);
        Map<Integer, String> columns = donationColumnIndexes(header, donationColumns);
        for (int r = headerIndex + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            // The member table ends where the sheet's own summary begins; the analysis
            // blocks below it are not member data.
            if (!row.isEmpty() && normalize(row.get(0)).startsWith("สรุป"))
                break;
            String name = nameColumn < row.size() ? normalize(row.get(nameColumn)) : "";
            String status = statusColumn >= 0 && statusColumn < row.size() ? normalize(row.get(statusColumn)) : "";
            if (name.isEmpty() || status.isEmpty())
                continue; // blank separator rows between active and departed members
            // Status comes from Master; a donation row whose name is not in Master is
            // reported, never guessed.
            if (!masterNames.contains(name)) {
                warn("DONATION_NAME_NOT_IN_MASTER", name);
                continue;
            }
            // Departed or unknown-status members were already reported (or skipped) from
            // Master, so they are skipped here quietly.
            String masterState = masterStatus.get(name);
            if (!"ปกติ".equals(masterState) && !"สมาชิกใหม่".equals(masterState))
                continue;
            String memberId = members.get(name);
            if (memberId != null)
                addDonations(memberId, name, row, columns);
        }
    }

    /**
     * Returns the memberId to import into, or null when the row is skipped (left
     * the guild, or mapped to null).
     * @param name ชื่อที่จะนำไปใช้
     * @param status ค่า status ชนิด String ที่เมธอดรับมา
     * @param members ค่า members ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     * @return ข้อความ
     */
    private String target(String name, String status, Map<String, String> members) {
        switch (status) {
            case "ออก/พ้นสภาพ" -> {
                if (!skippedDeparted.contains(name))
                    skippedDeparted.add(name);
                return null;
            }
            case "ปกติ", "สมาชิกใหม่" -> {
            }
            default -> {
                error("UNKNOWN_STATUS", name);
                return null;
            }
        }
        if (!members.containsKey(name)) {
            error("UNMAPPED_MEMBER", name);
            return null;
        }
        String memberId = members.get(name);
        if (memberId == null && !skippedByMapping.contains(name))
            skippedByMapping.add(name);
        return memberId;
    }

    /**
     * หาคอลัมน์บริจาคและวันที่ตาม mapping ถ้าคอลัมน์บริจาคไม่ถูกระบุไว้จะรายงาน
     * error
     * @param header ค่า header ชนิด {@code List<String>} ที่เมธอดรับมา
     * @param donationColumns ค่า donationColumns ชนิด {@code Map<String, String>} ที่เมธอดรับมา
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<Integer, String>}
     */
    private Map<Integer, String> donationColumnIndexes(List<String> header, Map<String, String> donationColumns) {
        LinkedHashMap<Integer, String> result = new LinkedHashMap<Integer, String>();
        for (int c = 0; c < header.size(); c++) {
            String date = donationColumns.get(header.get(c));
            if (date != null)
                result.put(c, date);
            // A donation column the mapping does not name would be dropped silently, so it
            // stops the import instead.
            else if (header.get(c).startsWith("บริจาค") && !ignoredDonationColumns.contains(header.get(c)))
                error("DONATION_COLUMN_NOT_MAPPED", header.get(c));
        }
        return result;
    }

    /**
     * อ่านยอดบริจาคของสมาชิกหนึ่งแถว ข้ามช่องว่าง ช่องที่อ่านไม่ได้เป็น error
     * วันเดียวกันยอดต่างกันเป็น error
     * @param memberId รหัสสมาชิก
     * @param name ชื่อที่จะนำไปใช้
     * @param row ค่า row ชนิด {@code List<String>} ที่เมธอดรับมา
     * @param columns ค่า columns ชนิด {@code Map<Integer, String>} ที่เมธอดรับมา
     */
    private void addDonations(String memberId, String name, List<String> row, Map<Integer, String> columns) {
        for (Map.Entry<Integer, String> entry : columns.entrySet()) {
            String cell = entry.getKey() < row.size() ? normalize(row.get(entry.getKey())).replace(",", "") : "";
            if (cell.isEmpty() || cell.equals("-"))
                continue;
            if (!cell.matches("\\d{1,13}") || Long.parseLong(cell) > LeaguePerformanceRequestValidator.MAX_DONATION) {
                error("DONATION_CELL_UNREADABLE", name);
                continue;
            }
            String date;
            try {
                date = LeaguePerformanceRequestValidator.date(entry.getValue());
            } catch (InvalidRequestException exception) {
                continue;
            }
            DonationRecord record = new DonationRecord(Long.parseLong(cell), date);
            List<DonationRecord> list = donations.computeIfAbsent(memberId, key -> new ArrayList<>());
            Optional<DonationRecord> same = list.stream().filter(existing -> existing.recordedOn().equals(date))
                    .findFirst();
            if (same.isEmpty())
                list.add(record);
            else if (same.get().total() != record.total())
                error("DONATION_CONFLICT_SAME_DATE", name + " " + date);
        }
    }

    private static final LeaguePerformanceRequestValidator.ScoreWrite INVALID = new LeaguePerformanceRequestValidator.ScoreWrite("", null, null);

    /**
     * แปลงช่องคะแนนเป็น ScoreWrite (ว่าง=null, ขีด=ABSENT, ไม่มีคะแนน=NO_SCORE,
     * ตัวเลข=SCORE, อื่นๆ=INVALID)
     * @param memberId รหัสสมาชิก
     * @param cell ค่า cell ชนิด String ที่เมธอดรับมา
     * @return ค่าชนิด LeaguePerformanceRequestValidator.ScoreWrite
     */
    static LeaguePerformanceRequestValidator.ScoreWrite scoreCell(String memberId, String cell) {
        if (cell.isEmpty())
            return null; // not recorded
        if (cell.equals("-") || cell.equals("–"))
            return new LeaguePerformanceRequestValidator.ScoreWrite(memberId, ScoreKind.ABSENT, null);
        if (cell.equals("ไม่มีคะแนน"))
            return new LeaguePerformanceRequestValidator.ScoreWrite(memberId, ScoreKind.NO_SCORE, null);
        String digits = cell.replace(",", "");
        if (!digits.matches("\\d{1,8}") || Integer.parseInt(digits) > LeaguePerformanceRequestValidator.MAX_SCORE)
            return INVALID;
        return new LeaguePerformanceRequestValidator.ScoreWrite(memberId, ScoreKind.SCORE, Integer.parseInt(digits));
    }

    /**
     * "20-ก.ย.-69" (Buddhist year, 2 or 4 digits) or ISO "2026-09-20".
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    static String sheetDate(String value) {
        try {
            return LeaguePerformanceRequestValidator.date(value);
        } catch (InvalidRequestException ignored) {
        }
        Matcher matcher = THAI_DATE.matcher(value);
        if (!matcher.matches())
            return null;
        Integer month = THAI_MONTHS.get(matcher.group(2));
        if (month == null)
            return null;
        int year = Integer.parseInt(matcher.group(3));
        int buddhist = year < 100 ? 2500 + year : year;
        String iso = String.format("%04d-%02d-%02d", buddhist - 543, month, Integer.parseInt(matcher.group(1)));
        try {
            return LeaguePerformanceRequestValidator.date(iso);
        } catch (InvalidRequestException exception) {
            return null;
        }
    }

    /**
     * หาเลขแถวหัวตารางที่มีหัวคอลัมน์ชื่อสมาชิก ถ้าไม่พบคืน -1
     *
     * @param rows ค่า rows ชนิด {@code List<List<String>>} ที่เมธอดรับมา
     * @return จำนวนเต็ม
     */
    private static int headerRow(List<List<String>> rows) {
        for (int r = 0; r < rows.size(); r++)
            if (rows.get(r).contains(NAME_HEADER))
                return r;
        return -1;
    }

    /**
     * จัดข้อความให้เป็นรูปมาตรฐาน (NFC ยุบช่องว่าง ตัดหัวท้าย) null เป็นข้อความว่าง
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    static String normalize(String value) {
        return value == null ? ""
                : Normalizer.normalize(value, Normalizer.Form.NFC).replaceAll("(?U)\\s+", " ").strip();
    }

    /**
     * บันทึก issue ระดับ error ถ้ายังไม่มี issue เดียวกัน
     *
     * @param code ค่า code ชนิด String ที่เมธอดรับมา
     * @param where ค่า where ชนิด String ที่เมธอดรับมา
     */
    private void error(String code, String where) {
        PerformanceImportPlan.Issue issue = new Issue("error", code, where);
        if (!issues.contains(issue))
            issues.add(issue);
    }

    /**
     * บันทึก issue ระดับ warning ถ้ายังไม่มี issue เดียวกัน
     *
     * @param code ค่า code ชนิด String ที่เมธอดรับมา
     * @param where ค่า where ชนิด String ที่เมธอดรับมา
     */
    private void warn(String code, String where) {
        PerformanceImportPlan.Issue issue = new Issue("warning", code, where);
        if (!issues.contains(issue))
            issues.add(issue);
    }

    /**
     * Minimal RFC 4180 reader: quoted fields, doubled quotes, and line breaks
     * inside quotes. Cells are normalized.
     */
    static final class Csv {
        /** ซ่อน constructor เพราะเป็นคลาส utility ไม่ให้สร้าง instance */
        private Csv() {
        }

        /**
         * แยกข้อความ CSV เป็นแถวและช่อง รองรับเครื่องหมายคำพูดและ BOM นำหน้า
         *
         * @param text ค่า text ชนิด String ที่เมธอดรับมา
         * @return รายการรายการข้อความ
         */
        static List<List<String>> parse(String text) {
            ArrayList<List<String>> rows = new ArrayList<List<String>>();
            ArrayList<String> row = new ArrayList<String>();
            StringBuilder cell = new StringBuilder();
            boolean quoted = false;
            String source = text.startsWith("﻿") ? text.substring(1) : text;
            for (int i = 0; i < source.length(); i++) {
                char ch = source.charAt(i);
                if (quoted) {
                    if (ch == '"' && i + 1 < source.length() && source.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else if (ch == '"')
                        quoted = false;
                    else
                        cell.append(ch);
                } else if (ch == '"')
                    quoted = true;
                else if (ch == ',') {
                    row.add(normalize(cell.toString()));
                    cell.setLength(0);
                } else if (ch == '\n' || ch == '\r') {
                    if (ch == '\r' && i + 1 < source.length() && source.charAt(i + 1) == '\n')
                        i++;
                    row.add(normalize(cell.toString()));
                    cell.setLength(0);
                    rows.add(row);
                    row = new ArrayList<>();
                } else
                    cell.append(ch);
            }
            if (cell.length() > 0 || !row.isEmpty()) {
                row.add(normalize(cell.toString()));
                rows.add(row);
            }
            return rows;
        }
    }
}
