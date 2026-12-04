package com.burapa.guildseedfinder.admin.common;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.common.firebase.FirestoreDocumentIdValidator;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.burapa.guildseedfinder.flower.Model.FlowerName;

public final class AdminRequestValidator {
    /** ป้องกันการสร้าง instance เพราะเป็น utility class */
    private AdminRequestValidator() {}

    public record AccountCreate(String username, String temporaryPassword, UserRole role, String memberId) {
        /**
         * ซ่อนข้อมูลตอนแปลงเป็นข้อความ เพื่อไม่ให้รหัสผ่านหลุดลง log
         *
         * @return ข้อความ
         */
        @Override public String toString() { return "AccountCreate[redacted]"; }
    }
    public record AccountPatch(String username, UserRole role, boolean memberIdPresent, String memberId, Boolean active) {}
    public record MemberCreate(String gameName, String nickname, boolean active) {}
    public record MemberPatch(String gameName, boolean nicknamePresent, String nickname, Boolean active) {}

    /**
     * ตรวจและแปลง body ของคำขอสร้างบัญชีเป็น AccountCreate
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด AccountCreate
     */
    public static AccountCreate accountCreate(Map<String, Object> body) {
        fields(body, Set.of("username", "temporaryPassword", "role", "memberId"));
        String username = username(body.get("username"));
        String password = password(body.get("temporaryPassword"));
        UserRole role = role(body.get("role"));
        String memberId = optionalMemberId(body.get("memberId"));
        requireMemberMapping(role, memberId);
        return new AccountCreate(username, password, role, memberId);
    }

    /**
     * ตรวจและแปลง body ของคำขอแก้บัญชีเป็น AccountPatch
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด AccountPatch
     */
    public static AccountPatch accountPatch(Map<String, Object> body) {
        fields(body, Set.of("username", "role", "memberId", "active"));
        return new AccountPatch(body.containsKey("username") ? username(body.get("username")) : null,
                body.containsKey("role") ? role(body.get("role")) : null,
                body.containsKey("memberId"), optionalMemberId(body.get("memberId")),
                body.containsKey("active") ? bool(body.get("active")) : null);
    }

    /**
     * รวมค่าที่แก้เข้ากับโปรไฟล์ปัจจุบัน ห้ามเปลี่ยน username
     *
     * @param current โปรไฟล์บัญชี ที่ส่งเข้าเมธอด
     * @param patch ค่า patch ชนิด AccountPatch ที่เมธอดรับมา
     * @return โปรไฟล์บัญชี
     */
    public static UserProfile merge(UserProfile current, AccountPatch patch) {
        if (patch.username() != null && !patch.username().equals(current.username().toLowerCase(Locale.ROOT)))
            throw new InvalidRequestException(); // Username migration is deliberately unavailable in MVP.
        UserRole role = patch.role() == null ? current.role() : patch.role();
        String memberId = patch.memberIdPresent() ? patch.memberId() : current.memberId();
        requireMemberMapping(role, memberId);
        return new UserProfile(current.uid(), current.username(), role, memberId,
                patch.active() == null ? current.active() : patch.active());
    }

    /**
     * ตรวจและแปลง body ของคำขอสร้างสมาชิกเป็น MemberCreate (active เริ่มต้นเป็น true)
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด MemberCreate
     */
    public static MemberCreate memberCreate(Map<String, Object> body) {
        fields(body, Set.of("gameName", "nickname", "active"));
        return new MemberCreate(name(body.get("gameName")), nickname(body.get("nickname")),
                !body.containsKey("active") || bool(body.get("active")));
    }

    /**
     * ตรวจและแปลง body ของคำขอแก้สมาชิกเป็น MemberPatch
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @return ค่าชนิด MemberPatch
     */
    public static MemberPatch memberPatch(Map<String, Object> body) {
        fields(body, Set.of("gameName", "nickname", "active"));
        return new MemberPatch(body.containsKey("gameName") ? name(body.get("gameName")) : null,
                body.containsKey("nickname"), nickname(body.get("nickname")),
                body.containsKey("active") ? bool(body.get("active")) : null);
    }

    /**
     * ตรวจ body ของคำขอรีเซ็ตรหัสผ่านและคืนรหัสผ่านใหม่
     *
     * @param body ข้อมูลที่รับมา ได้แก่ รหัสผ่านชั่วคราวใหม่ (temporaryPassword)
     * @return ข้อความ
     */
    public static String resetPassword(Map<String, Object> body) {
        fields(body, Set.of("temporaryPassword"));
        return password(body.get("temporaryPassword"));
    }

    /**
     * ตรวจรูปแบบ uid ถ้าไม่ถูกต้องโยน InvalidRequestException
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String uid(String value) {
        if (value == null || value.isBlank() || value.length() > 128 || value.contains("/")
                || !FirestoreDocumentIdValidator.usable(value) || value.chars().anyMatch(Character::isISOControl))
            throw new InvalidRequestException();
        return value;
    }

    /**
     * ตรวจรูปแบบ memberId ถ้าไม่ถูกต้องโยน InvalidRequestException
     *
     * @param value ค่า value ชนิด String ที่เมธอดรับมา
     * @return ข้อความ
     */
    public static String memberId(String value) {
        if (!FirestoreDocumentIdValidator.isMemberId(value)) throw new InvalidRequestException();
        return value;
    }

    /**
     * ตรวจว่า body ไม่ว่างและมีเฉพาะ field ที่อนุญาต
     *
     * @param body ค่า body ชนิด {@code Map<String, Object>} ที่เมธอดรับมา
     * @param allowed ค่า allowed ชนิด {@code Set<String>} ที่เมธอดรับมา
     */
    private static void fields(Map<String, Object> body, Set<String> allowed) {
        if (body == null || body.isEmpty() || !allowed.containsAll(body.keySet())) throw new InvalidRequestException();
    }
    /**
     * ตรวจ username แล้วคืนค่าที่ trim และเป็นตัวพิมพ์เล็ก
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String username(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        if (!FirestoreDocumentIdValidator.isUsername(normalized)) throw new InvalidRequestException();
        return normalized;
    }
    /**
     * ตรวจว่ารหัสผ่านเป็นข้อความยาว 6 ถึง 20 ตัวอักษร
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String password(Object value) {
        if (!(value instanceof String text) || text.length() < 6 || text.length() > 20) throw new InvalidRequestException();
        return text;
    }
    /**
     * แปลงข้อความเป็น UserRole ถ้าไม่ถูกต้องโยน InvalidRequestException
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return บทบาทของบัญชี
     */
    private static UserRole role(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        try { return UserRole.valueOf(text); }
        catch (IllegalArgumentException exception) { throw new InvalidRequestException(); }
    }
    /**
     * ตรวจ memberId ที่ไม่บังคับ (null ได้)
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String optionalMemberId(Object value) {
        if (value == null) return null;
        if (!(value instanceof String text)) throw new InvalidRequestException();
        return memberId(text);
    }
    /**
     * ตรวจว่า role MEMBER ต้องมี memberId
     *
     * @param role บทบาทของบัญชี
     * @param memberId รหัสสมาชิก
     */
    private static void requireMemberMapping(UserRole role, String memberId) {
        if (role == UserRole.MEMBER && memberId == null) throw new InvalidRequestException();
    }
    /**
     * ตรวจว่าค่าเป็น Boolean
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ผลการตรวจสอบ (true หรือ false)
     */
    private static boolean bool(Object value) {
        if (!(value instanceof Boolean flag)) throw new InvalidRequestException();
        return flag;
    }
    /**
     * ตรวจชื่อเกม (ห้ามว่าง ยาวไม่เกิน 100) แล้วคืนค่าที่ trim
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String name(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String trimmed = FlowerName.stripInvisible(text).replace((char) 0xA0, ' ').strip();
        if (trimmed.isEmpty() || trimmed.codePointCount(0, trimmed.length()) > 100) throw new InvalidRequestException();
        return trimmed;
    }
    /**
     * ตรวจชื่อเล่น (null ได้ ยาวไม่เกิน 100) ค่าว่างจะกลายเป็น null
     *
     * @param value ค่า value ชนิด Object ที่เมธอดรับมา
     * @return ข้อความ
     */
    private static String nickname(Object value) {
        if (value == null) return null;
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String trimmed = FlowerName.stripInvisible(text).replace((char) 0xA0, ' ').strip();
        if (trimmed.codePointCount(0, trimmed.length()) > 100) throw new InvalidRequestException();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
