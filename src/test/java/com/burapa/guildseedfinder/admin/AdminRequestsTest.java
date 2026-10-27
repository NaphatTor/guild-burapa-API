package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AdminRequestsTest {
    @Test
    void normalizesUsernameAndPreservesPassword() {
        var request = AdminRequests.accountCreate(Map.of("username", "  Muffin  ", "temporaryPassword", " pass12 ",
                "role", "MEMBER", "memberId", "member-1"));
        assertEquals("muffin", request.username());
        assertEquals(" pass12 ", request.temporaryPassword());
        assertEquals("muffin@burapa-ed6dd.firebaseapp.com", new PendingAccount("u", request.username(), request.role(), request.memberId()).internalEmail());
        assertFalse(request.toString().contains(request.temporaryPassword()));
    }

    @Test
    void rejectsInvalidUsernamePasswordRoleAndUnmappedMember() {
        for (String username : new String[]{"ab", "a@b", "a/b", "a b", "a".repeat(51)}) {
            var body = validAccount(); body.put("username", username);
            assertThrows(InvalidRequestException.class, () -> AdminRequests.accountCreate(body));
        }
        for (String password : new String[]{"12345", "a".repeat(21)}) {
            var body = validAccount(); body.put("temporaryPassword", password);
            assertThrows(InvalidRequestException.class, () -> AdminRequests.accountCreate(body));
        }
        var body = validAccount(); body.put("role", "OWNER");
        assertThrows(InvalidRequestException.class, () -> AdminRequests.accountCreate(body));
        body.put("role", "MEMBER"); body.remove("memberId");
        assertThrows(InvalidRequestException.class, () -> AdminRequests.accountCreate(body));
        body.put("role", "ADMIN");
        assertNull(AdminRequests.accountCreate(body).memberId());
    }

    @Test
    void acceptsPasswordBoundariesAndRejectsUnknownFieldsOrWrongTypes() {
        var body = validAccount(); body.put("temporaryPassword", "123456");
        assertNotNull(AdminRequests.accountCreate(body));
        body.put("temporaryPassword", "a".repeat(20));
        assertNotNull(AdminRequests.accountCreate(body));
        body.put("internalEmail", "external@example.test");
        assertThrows(InvalidRequestException.class, () -> AdminRequests.accountCreate(body));
        assertThrows(InvalidRequestException.class, () -> AdminRequests.memberCreate(Map.of("gameName", 123)));
        assertThrows(InvalidRequestException.class, () -> AdminRequests.memberPatch(Map.of("active", "false")));
        assertThrows(InvalidRequestException.class, () -> AdminRequests.accountPatch(Map.of()));
    }

    @Test
    void accountPatchPreservesUnspecifiedMappingAndRefusesRename() {
        var current = new UserProfile("u", "member1", UserRole.MEMBER, "member-1", true);
        var result = AdminRequests.merge(current, AdminRequests.accountPatch(Map.of("active", false)));
        assertFalse(result.active()); assertEquals("member-1", result.memberId());
        assertThrows(InvalidRequestException.class, () -> AdminRequests.merge(current,
                AdminRequests.accountPatch(Map.of("username", "renamed"))));
        var clear = new HashMap<String, Object>(); clear.put("memberId", null);
        assertThrows(InvalidRequestException.class, () -> AdminRequests.merge(current, AdminRequests.accountPatch(clear)));
        clear.put("role", "ADMIN");
        assertNull(AdminRequests.merge(current, AdminRequests.accountPatch(clear)).memberId());
    }

    @Test
    void memberValidationTrimsNamesSupportsNullableNicknameAndProtectsSeedVersion() {
        var created = AdminRequests.memberCreate(Map.of("gameName", "  Player  ", "nickname", "  Nick  "));
        assertEquals("Player", created.gameName()); assertEquals("Nick", created.nickname()); assertTrue(created.active());
        assertThrows(InvalidRequestException.class, () -> AdminRequests.memberCreate(Map.of("gameName", " ")));
        assertThrows(InvalidRequestException.class, () -> AdminRequests.memberCreate(Map.of("gameName", "a".repeat(101))));
        assertThrows(InvalidRequestException.class, () -> AdminRequests.memberPatch(Map.of("seedVersion", 0)));
        var clear = new HashMap<String, Object>(); clear.put("nickname", null);
        assertTrue(AdminRequests.memberPatch(clear).nicknamePresent());
        assertNull(AdminRequests.memberPatch(clear).nickname());
        assertFalse(AdminRequests.memberPatch(Map.of("active", false)).nicknamePresent());
    }

    @Test
    void pathValidationRefusesMalformedDocumentIds() {
        for (String path : new String[]{"../x", "/", ".", "..", ""}) {
            assertThrows(InvalidRequestException.class, () -> AdminRequests.memberId(path));
            assertThrows(InvalidRequestException.class, () -> AdminRequests.uid(path));
        }
    }

    private static Map<String, Object> validAccount() {
        return new HashMap<>(Map.of("username", "member1", "temporaryPassword", "test123", "role", "MEMBER", "memberId", "member-1"));
    }
}
