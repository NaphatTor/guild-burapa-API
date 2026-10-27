package com.burapa.guildseedfinder.admin;

import com.burapa.guildseedfinder.auth.UserProfile;
import com.burapa.guildseedfinder.auth.UserRole;
import com.burapa.guildseedfinder.common.error.InvalidRequestException;
import com.burapa.guildseedfinder.member.MemberSummary;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.access.AccessDeniedException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AdminMemberServiceTest {
    private final AdminMemberDao dao = mock(AdminMemberDao.class);
    private final AdminMemberService service = new AdminMemberService(dao);

    @Test
    void createsNormalizedMemberAndPatchesStatus() {
        var expected = new MemberSummary("id", "Player", null, true, 0);
        when(dao.create(any())).thenReturn(expected);
        assertEquals(expected, service.create(AdminAccountServiceTest.ADMIN, Map.of("gameName", " Player ")));
        var captor = ArgumentCaptor.forClass(AdminRequests.MemberCreate.class);
        verify(dao).create(captor.capture()); assertEquals("Player", captor.getValue().gameName());
        service.patch(AdminAccountServiceTest.ADMIN, "id", Map.of("active", false));
        verify(dao).patch(eq("id"), argThat(patch -> Boolean.FALSE.equals(patch.active())));
    }

    @Test
    void rejectsMemberActorAndProtectedFieldsBeforeWrite() {
        var member = new UserProfile("u", "member1", UserRole.MEMBER, "id", true);
        assertThrows(AccessDeniedException.class, () -> service.create(member, Map.of("gameName", "Player")));
        assertThrows(AccessDeniedException.class, () -> service.patch(member, "id", Map.of("active", false)));
        assertThrows(InvalidRequestException.class, () -> service.patch(AdminAccountServiceTest.ADMIN, "id", Map.of("seedVersion", 0)));
        verifyNoInteractions(dao);
    }
}
