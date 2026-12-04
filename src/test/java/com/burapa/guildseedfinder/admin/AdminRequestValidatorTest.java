package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.admin.common.AdminRequestValidator;

import com.burapa.guildseedfinder.admin.account.service.*;
import com.burapa.guildseedfinder.admin.account.Model.PendingAccount;
import com.burapa.guildseedfinder.admin.member.service.*;
import com.burapa.guildseedfinder.admin.account.controller.AdminAccountController;
import com.burapa.guildseedfinder.admin.member.controller.AdminMemberController;

import com.burapa.guildseedfinder.auth.Model.UserProfile;
import com.burapa.guildseedfinder.auth.Model.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AdminRequestValidatorTest {
    /** ทดสอบกรณี normalizesUsernameAndPreservesPassword */
    @Test
    void normalizesUsernameAndPreservesPassword() {
        AdminRequestValidator.AccountCreate request = AdminRequestValidator.accountCreate(Map.of("username", "  Muffin  ", "temporaryPassword", " pass12 ",
                "role", "MEMBER", "memberId", "member-1"));
        assertEquals("muffin", request.username());
        assertEquals(" pass12 ", request.temporaryPassword());
        assertEquals("muffin@burapa-ed6dd.firebaseapp.com", new PendingAccount("u", request.username(), request.role(), request.memberId()).internalEmail());
        assertFalse(request.toString().contains(request.temporaryPassword()));
    }

    /** ทดสอบกรณี rejectsInvalidUsernamePasswordRoleAndUnmappedMember */
    @Test
    void rejectsInvalidUsernamePasswordRoleAndUnmappedMember() {
        for (String username : new String[]{"ab", "a@b", "a/b", "a b", "a".repeat(51)}) {
            Map<String,Object> body = validAccount(); body.put("username", username);
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountCreate(body));
        }
        for (String password : new String[]{"12345", "a".repeat(21)}) {
            Map<String,Object> body = validAccount(); body.put("temporaryPassword", password);
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountCreate(body));
        }
        Map<String,Object> body = validAccount(); body.put("role", "OWNER");
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountCreate(body));
        body.put("role", "MEMBER"); body.remove("memberId");
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountCreate(body));
        body.put("role", "ADMIN");
        assertNull(AdminRequestValidator.accountCreate(body).memberId());
    }

    /** ทดสอบกรณี acceptsPasswordBoundariesAndRejectsUnknownFieldsOrWrongTypes */
    @Test
    void acceptsPasswordBoundariesAndRejectsUnknownFieldsOrWrongTypes() {
        Map<String,Object> body = validAccount(); body.put("temporaryPassword", "123456");
        assertNotNull(AdminRequestValidator.accountCreate(body));
        body.put("temporaryPassword", "a".repeat(20));
        assertNotNull(AdminRequestValidator.accountCreate(body));
        body.put("internalEmail", "external@example.test");
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountCreate(body));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberCreate(Map.of("gameName", 123)));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberPatch(Map.of("active", "false")));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.accountPatch(Map.of()));
    }

    /** ทดสอบกรณี accountPatchPreservesUnspecifiedMappingAndRefusesRename */
    @Test
    void accountPatchPreservesUnspecifiedMappingAndRefusesRename() {
        UserProfile current = new UserProfile("u", "member1", UserRole.MEMBER, "member-1", true);
        UserProfile result = AdminRequestValidator.merge(current, AdminRequestValidator.accountPatch(Map.of("active", false)));
        assertFalse(result.active()); assertEquals("member-1", result.memberId());
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.merge(current,
                AdminRequestValidator.accountPatch(Map.of("username", "renamed"))));
        HashMap<String,Object> clear = new HashMap<String, Object>(); clear.put("memberId", null);
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.merge(current, AdminRequestValidator.accountPatch(clear)));
        clear.put("role", "ADMIN");
        assertNull(AdminRequestValidator.merge(current, AdminRequestValidator.accountPatch(clear)).memberId());
    }

    /** ทดสอบกรณี memberValidationTrimsNamesSupportsNullableNicknameAndProtectsSeedVersion */
    @Test
    void memberValidationTrimsNamesSupportsNullableNicknameAndProtectsSeedVersion() {
        AdminRequestValidator.MemberCreate created = AdminRequestValidator.memberCreate(Map.of("gameName", "  Player  ", "nickname", "  Nick  "));
        assertEquals("Player", created.gameName()); assertEquals("Nick", created.nickname()); assertTrue(created.active());
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberCreate(Map.of("gameName", " ")));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberCreate(Map.of("gameName", "a".repeat(101))));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberPatch(Map.of("seedVersion", 0)));
        HashMap<String,Object> clear = new HashMap<String, Object>(); clear.put("nickname", null);
        assertTrue(AdminRequestValidator.memberPatch(clear).nicknamePresent());
        assertNull(AdminRequestValidator.memberPatch(clear).nickname());
        assertFalse(AdminRequestValidator.memberPatch(Map.of("active", false)).nicknamePresent());
    }

    /** ทดสอบกรณี unicodeWhitespaceNameIsRefusedSoTheReadSideNeverSeesABlankGameName */
    @Test
    void unicodeWhitespaceNameIsRefusedSoTheReadSideNeverSeesABlankGameName() {
        // Characters are built from code points so no invisible or control character lives in this source file.
        String ideographic = String.valueOf((char) 0x3000), nbsp = String.valueOf((char) 0xA0), zwsp = String.valueOf((char) 0x200B);
        String bom = String.valueOf((char) 0xFEFF), bell = String.valueOf((char) 7), nul = String.valueOf((char) 0);
        for (String invisible : new String[] {ideographic, nbsp + ideographic, zwsp, bom, bell + nul}) {
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberCreate(Map.of("gameName", invisible)));
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberPatch(Map.of("gameName", invisible)));
        }
        assertEquals("Player", AdminRequestValidator.memberCreate(Map.of("gameName", ideographic + "Player" + ideographic)).gameName());
        assertEquals("Player", AdminRequestValidator.memberCreate(Map.of("gameName", zwsp + "Player" + nbsp)).gameName());
        assertNull(AdminRequestValidator.memberCreate(Map.of("gameName", "Player", "nickname", ideographic)).nickname());
    }

    /** ทดสอบกรณี namesAreCountedInCharactersNotUtf16UnitsAndReservedIdsAreRefused */
    @Test
    void namesAreCountedInCharactersNotUtf16UnitsAndReservedIdsAreRefused() {
        String emoji = new StringBuilder().appendCodePoint(0x1F338).toString();
        assertEquals(100, AdminRequestValidator.memberCreate(Map.of("gameName", emoji.repeat(100))).gameName().codePointCount(0, emoji.repeat(100).length()));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberCreate(Map.of("gameName", emoji.repeat(101))));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberId("__x__"));
        assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.uid("__x__"));
        assertEquals("member-1", AdminRequestValidator.memberId("member-1"));
    }

    /** ทดสอบกรณี pathValidationRefusesMalformedDocumentIds */
    @Test
    void pathValidationRefusesMalformedDocumentIds() {
        for (String path : new String[]{"../x", "/", ".", "..", ""}) {
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.memberId(path));
            assertThrows(InvalidRequestException.class, () -> AdminRequestValidator.uid(path));
        }
    }

    /**
     * ส่งผลจาก validAccount กลับให้ส่วนที่เรียกใช้
     *
     * @return ข้อมูลที่จับคู่คีย์กับค่าตามชนิด {@code Map<String, Object>}
     */
    private static Map<String, Object> validAccount() {
        return new HashMap<>(Map.of("username", "member1", "temporaryPassword", "test123", "role", "MEMBER", "memberId", "member-1"));
    }
}
