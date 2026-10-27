package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class AdminRequests {
    private AdminRequests() {}

    record AccountCreate(String username, String temporaryPassword, UserRole role, String memberId) {
        @Override public String toString() { return "AccountCreate[redacted]"; }
    }
    record AccountPatch(String username, UserRole role, boolean memberIdPresent, String memberId, Boolean active) {}
    record MemberCreate(String gameName, String nickname, boolean active) {}
    record MemberPatch(String gameName, boolean nicknamePresent, String nickname, Boolean active) {}

    static AccountCreate accountCreate(Map<String, Object> body) {
        fields(body, Set.of("username", "temporaryPassword", "role", "memberId"));
        String username = username(body.get("username"));
        String password = password(body.get("temporaryPassword"));
        UserRole role = role(body.get("role"));
        String memberId = optionalMemberId(body.get("memberId"));
        requireMemberMapping(role, memberId);
        return new AccountCreate(username, password, role, memberId);
    }

    static AccountPatch accountPatch(Map<String, Object> body) {
        fields(body, Set.of("username", "role", "memberId", "active"));
        return new AccountPatch(body.containsKey("username") ? username(body.get("username")) : null,
                body.containsKey("role") ? role(body.get("role")) : null,
                body.containsKey("memberId"), optionalMemberId(body.get("memberId")),
                body.containsKey("active") ? bool(body.get("active")) : null);
    }

    static UserProfile merge(UserProfile current, AccountPatch patch) {
        if (patch.username() != null && !patch.username().equals(current.username().toLowerCase(Locale.ROOT)))
            throw new InvalidRequestException(); // Username migration is deliberately unavailable in MVP.
        UserRole role = patch.role() == null ? current.role() : patch.role();
        String memberId = patch.memberIdPresent() ? patch.memberId() : current.memberId();
        requireMemberMapping(role, memberId);
        return new UserProfile(current.uid(), current.username(), role, memberId,
                patch.active() == null ? current.active() : patch.active());
    }

    static MemberCreate memberCreate(Map<String, Object> body) {
        fields(body, Set.of("gameName", "nickname", "active"));
        return new MemberCreate(name(body.get("gameName")), nickname(body.get("nickname")),
                !body.containsKey("active") || bool(body.get("active")));
    }

    static MemberPatch memberPatch(Map<String, Object> body) {
        fields(body, Set.of("gameName", "nickname", "active"));
        return new MemberPatch(body.containsKey("gameName") ? name(body.get("gameName")) : null,
                body.containsKey("nickname"), nickname(body.get("nickname")),
                body.containsKey("active") ? bool(body.get("active")) : null);
    }

    static String resetPassword(Map<String, Object> body) {
        fields(body, Set.of("temporaryPassword"));
        return password(body.get("temporaryPassword"));
    }

    static String uid(String value) {
        if (value == null || value.isBlank() || value.length() > 128 || value.contains("/")
                || value.equals(".") || value.equals("..") || value.chars().anyMatch(Character::isISOControl))
            throw new InvalidRequestException();
        return value;
    }

    static String memberId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._-]{1,1500}") || value.equals(".") || value.equals(".."))
            throw new InvalidRequestException();
        return value;
    }

    private static void fields(Map<String, Object> body, Set<String> allowed) {
        if (body == null || body.isEmpty() || !allowed.containsAll(body.keySet())) throw new InvalidRequestException();
    }
    private static String username(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        if (!normalized.matches("[a-z0-9._-]{3,50}")) throw new InvalidRequestException();
        return normalized;
    }
    private static String password(Object value) {
        if (!(value instanceof String text) || text.length() < 6 || text.length() > 20) throw new InvalidRequestException();
        return text;
    }
    private static UserRole role(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        try { return UserRole.valueOf(text); }
        catch (IllegalArgumentException exception) { throw new InvalidRequestException(); }
    }
    private static String optionalMemberId(Object value) {
        if (value == null) return null;
        if (!(value instanceof String text)) throw new InvalidRequestException();
        return memberId(text);
    }
    private static void requireMemberMapping(UserRole role, String memberId) {
        if (role == UserRole.MEMBER && memberId == null) throw new InvalidRequestException();
    }
    private static boolean bool(Object value) {
        if (!(value instanceof Boolean flag)) throw new InvalidRequestException();
        return flag;
    }
    private static String name(Object value) {
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.length() > 100) throw new InvalidRequestException();
        return trimmed;
    }
    private static String nickname(Object value) {
        if (value == null) return null;
        if (!(value instanceof String text)) throw new InvalidRequestException();
        String trimmed = text.trim();
        if (trimmed.length() > 100) throw new InvalidRequestException();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
