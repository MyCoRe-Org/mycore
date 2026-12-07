/*
 * This file is part of ***  M y C o R e  ***
 * See https://www.mycore.de/ for details.
 *
 * MyCoRe is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * MyCoRe is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with MyCoRe.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mycore.user.restapi.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mycore.common.MCRException;
import org.mycore.user.restapi.exception.MCRUserAlreadyExistsException;
import org.mycore.user.restapi.exception.MCRUserNotFoundException;
import org.mycore.user.restapi.exception.MCRUserValidationException;
import org.mycore.user.restapi.v2.dto.MCRCreateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUserDetail;
import org.mycore.user.restapi.v2.dto.MCRUserStandard;
import org.mycore.user.restapi.v2.dto.MCRUserSummary;
import org.mycore.user2.MCRRoleManager;
import org.mycore.user2.MCRUser;
import org.mycore.user2.MCRUserManager;

@ExtendWith(MockitoExtension.class)
class MCRUserServiceTest {

    @Mock
    private MCRUserDtoMapper userDtoMapper;

    private MCRUserService userService;

    @BeforeEach
    void setUp() {
        userService = new MCRUserService(userDtoMapper);
    }

    @Test
    void createUserShouldReturnDetail() {
        MCRCreateUserRequest request = buildCreateUserRequest("alice", "foo");
        MCRUser domainUser = mock(MCRUser.class);
        MCRUserDetail expectedDetail = mock(MCRUserDetail.class);
        List<MCRUser> ownedUsers = List.of();

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.exists("alice")).thenReturn(false);
            when(userDtoMapper.toDomain(request, null)).thenReturn(domainUser);
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(domainUser);
            mgr.when(() -> MCRUserManager.listUsers(domainUser)).thenReturn(ownedUsers);
            when(userDtoMapper.toDetail(domainUser, ownedUsers)).thenReturn(expectedDetail);

            MCRUserDetail result = userService.createUser(request);

            assertEquals(expectedDetail, result);
            verify(userDtoMapper).toDomain(request, null);
            mgr.verify(() -> MCRUserManager.createUser(domainUser));
            mgr.verify(() -> MCRUserManager.getUser((String) null), never());
            verify(userDtoMapper).toDetail(domainUser, ownedUsers);
        }
    }

    @Test
    void createUserShouldThrowAlreadyExistsWhenUserExists() {
        MCRCreateUserRequest request = buildCreateUserRequest("alice", "foo");

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.exists("alice")).thenReturn(true);
            assertThrows(MCRUserAlreadyExistsException.class, () -> userService.createUser(request));
            mgr.verify(() -> MCRUserManager.createUser(any()), never());
        }
    }

    @Test
    void createUserShouldThrowValidationExceptionWhenMCRExceptionOccurs() {
        MCRCreateUserRequest request = buildCreateUserRequest("alice", "foo");
        MCRUser domainUser = mock(MCRUser.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.exists("alice")).thenReturn(false);
            when(userDtoMapper.toDomain(request, null)).thenReturn(domainUser);
            mgr.when(() -> MCRUserManager.createUser(domainUser)).thenThrow(new MCRException("invalid data"));

            assertThrows(MCRUserValidationException.class, () -> userService.createUser(request));
            mgr.verify(() -> MCRUserManager.createUser(domainUser));
        }
    }

    private MCRCreateUserRequest buildCreateUserRequest(String name, String password) {
        return new MCRCreateUserRequest(name, null, null, password,
            null, false, null, null, null, null);
    }

    @Test
    void getUserSummaryShouldReturnMappedSummary() {
        MCRUser user = mock(MCRUser.class);
        MCRUserSummary summary = mock(MCRUserSummary.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(user);
            when(userDtoMapper.toSummary(user)).thenReturn(summary);

            assertEquals(summary, userService.getUserSummary("alice"));
            verify(userDtoMapper).toSummary(user);
        }
    }

    @Test
    void getUserSummaryShouldThrowNotFoundWhenUserMissing() {
        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("unknown")).thenReturn(null);

            assertThrows(MCRUserNotFoundException.class, () -> userService.getUserSummary("unknown"));
        }
    }

    @Test
    void getUserDetailShouldReturnMappedDetail() {
        MCRUser user = mock(MCRUser.class);
        MCRUserDetail detail = mock(MCRUserDetail.class);
        List<MCRUser> ownedUsers = List.of();

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(user);
            mgr.when(() -> MCRUserManager.listUsers(user)).thenReturn(ownedUsers);
            when(userDtoMapper.toDetail(user, ownedUsers)).thenReturn(detail);

            assertEquals(detail, userService.getUserDetail("alice"));
            verify(userDtoMapper).toDetail(user, ownedUsers);
        }
    }

    @Test
    void getPatchSourceShouldReturnDetailAndPasswordHint() {
        MCRUser user = mock(MCRUser.class);
        MCRUserDetail detail = mock(MCRUserDetail.class);
        List<MCRUser> ownedUsers = List.of();
        when(user.getHint()).thenReturn("hint");

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(user);
            mgr.when(() -> MCRUserManager.listUsers(user)).thenReturn(ownedUsers);
            when(userDtoMapper.toDetail(user, ownedUsers)).thenReturn(detail);

            MCRUserService.MCRUserPatchSource source = userService.getPatchSource("alice");

            assertEquals(detail, source.user());
            assertEquals("hint", source.passwordHint());
        }
    }

    @Test
    void getUserStandardShouldReturnMappedStandard() {
        MCRUser user = mock(MCRUser.class);
        MCRUserStandard standard = mock(MCRUserStandard.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(user);
            when(userDtoMapper.toStandard(user)).thenReturn(standard);

            assertEquals(standard, userService.getUserStandard("alice"));
            verify(userDtoMapper).toStandard(user);
        }
    }

    @Test
    void listStandardShouldReturnPagedResultsWithTotal() {
        MCRUserService.MCRUserFilter filter = new MCRUserService.MCRUserFilter("a*", "local", null, null);
        MCRUser u0 = mock(MCRUser.class);
        MCRUser u1 = mock(MCRUser.class);
        MCRUserStandard s0 = mock(MCRUserStandard.class);
        MCRUserStandard s1 = mock(MCRUserStandard.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.listUsers("a*", "local", null, null, null, null, 0, 2))
                .thenReturn(List.of(u0, u1));
            mgr.when(() -> MCRUserManager.countUsers("a*", "local", null, null))
                .thenReturn(3);
            when(userDtoMapper.toStandard(u0)).thenReturn(s0);
            when(userDtoMapper.toStandard(u1)).thenReturn(s1);

            MCRUserService.MCRUserPage<MCRUserStandard> page =
                userService.listStandard(filter, 0, 2);

            assertEquals(List.of(s0, s1), page.users());
            assertEquals(3L, page.total());

            verify(userDtoMapper).toStandard(u0);
            verify(userDtoMapper).toStandard(u1);
        }
    }

    @Test
    void listStandardShouldSkipUsersBeforeOffset() {
        MCRUserService.MCRUserFilter filter = new MCRUserService.MCRUserFilter(null, null, null, null);
        MCRUser u2 = mock(MCRUser.class);
        MCRUserStandard s2 = mock(MCRUserStandard.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.listUsers(null, null, null, null, null, null, 2, 10))
                .thenReturn(List.of(u2));
            mgr.when(() -> MCRUserManager.countUsers(null, null, null, null))
                .thenReturn(3);
            when(userDtoMapper.toStandard(u2)).thenReturn(s2);

            MCRUserService.MCRUserPage<MCRUserStandard> page =
                userService.listStandard(filter, 2, 10);

            assertEquals(List.of(s2), page.users());
            assertEquals(3L, page.total());

            verify(userDtoMapper).toStandard(u2);
        }
    }

    @Test
    void listSummaryShouldReturnEmptyPageWhenNoUsersExist() {
        MCRUserService.MCRUserFilter filter = new MCRUserService.MCRUserFilter(null, null, null, null);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.listUsers(null, null, null, null))
                .thenReturn(List.of());

            MCRUserService.MCRUserPage<MCRUserSummary> page =
                userService.listSummary(filter, 0, 10);

            assertTrue(page.users().isEmpty());
            assertEquals(0, page.total());

            verifyNoInteractions(userDtoMapper);
        }
    }

    @Test
    void updateUserShouldApplyUpdateAndReturnDetail() {
        MCRUpdateUserRequest request = mock(MCRUpdateUserRequest.class);
        MCRUser existing = mock(MCRUser.class);
        MCRUser updated = mock(MCRUser.class);
        MCRUserDetail detail = mock(MCRUserDetail.class);
        List<MCRUser> ownedUsers = List.of();

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice"))
                .thenReturn(existing)
                .thenReturn(updated);
            when(updated.getUserName()).thenReturn("alice");
            when(request.owner()).thenReturn(null);  // kein Owner
            when(userDtoMapper.applyUpdate(existing, request, null)).thenReturn(updated);
            mgr.when(() -> MCRUserManager.listUsers(updated)).thenReturn(ownedUsers);
            when(userDtoMapper.toDetail(updated, ownedUsers)).thenReturn(detail);

            assertEquals(detail, userService.updateUser("alice", request));
            mgr.verify(() -> MCRUserManager.updateUser(updated));
            verify(userDtoMapper).applyUpdate(existing, request, null);
            verify(userDtoMapper).toDetail(updated, ownedUsers);
        }
    }

    @Test
    void updateUserShouldKeepPasswordHintWhenMissing() {
        assertEquals("stored", updateAliceWithPasswordHint(null, true));
    }

    @Test
    void updateUserShouldReplacePasswordHintWhenKept() {
        assertEquals("new", updateAliceWithPasswordHint("new", true));
    }

    @Test
    void updateUserShouldRemovePasswordHintWhenNotKept() {
        assertNull(updateAliceWithPasswordHint(null, false));
    }

    @Test
    void updateUserShouldThrowNotFoundWhenUserMissing() {
        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("ghost")).thenReturn(null);

            assertThrows(MCRUserNotFoundException.class,
                () -> userService.updateUser("ghost", mock(MCRUpdateUserRequest.class)));

            verifyNoInteractions(userDtoMapper);
        }
    }

    @Test
    void updateUserShouldThrowValidationExceptionWhenMCRExceptionOccurs() {
        MCRUpdateUserRequest request = mock(MCRUpdateUserRequest.class);
        MCRUser existing = mock(MCRUser.class);
        MCRUser updated = mock(MCRUser.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(existing);
            when(request.owner()).thenReturn(null);
            when(userDtoMapper.applyUpdate(existing, request, null)).thenReturn(updated);
            mgr.when(() -> MCRUserManager.updateUser(updated))
                .thenThrow(new MCRException("bad data"));

            assertThrows(MCRUserValidationException.class, () -> userService.updateUser("alice", request));

            mgr.verify(() -> MCRUserManager.updateUser(updated));
        }
    }

    @Test
    void deleteUserShouldDeleteUser() {
        MCRUser user = mock(MCRUser.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(user);

            userService.deleteUser("alice");

            mgr.verify(() -> MCRUserManager.deleteUser("alice"));
        }
    }

    @Test
    void deleteUserShouldDeleteExistingUser() {
        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("ghost")).thenReturn(null);

            assertThrows(MCRUserNotFoundException.class, () -> userService.deleteUser("ghost"));

            mgr.verify(() -> MCRUserManager.deleteUser((String) any()), never());
            mgr.verify(() -> MCRUserManager.deleteUser((MCRUser) any()), never());
        }
    }

    @Test
    void updateUserShouldRejectNullRole() {
        List<String> roles = new ArrayList<>();
        roles.add(null);

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, null, null, roles));
    }

    @Test
    void updateUserShouldRejectMalformedRole() {
        try (MockedStatic<MCRRoleManager> roleManager = mockStatic(MCRRoleManager.class)) {
            roleManager.when(() -> MCRRoleManager.getRole("a:b:c"))
                .thenThrow(new IllegalArgumentException("CategoryId is ambiguous: a:b:c"));

            assertUpdateRejected(
                new MCRUpdateUserRequest(null, null, null, null, false, null, null, null, List.of("a:b:c")));
        }
    }

    @Test
    void updateUserShouldRejectAttributeWithoutValue() {
        Map<String, List<String>> attributes = new HashMap<>();
        attributes.put("orcid", null);

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, attributes, null, null));
    }

    @Test
    void updateUserShouldAcceptAttributeWithEmptyValues() {
        MCRUpdateUserRequest request =
            new MCRUpdateUserRequest(null, null, null, null, false, null, Map.of("orcid", List.of()), null, null);
        MCRUser existing = mock(MCRUser.class);
        MCRUserDetail detail = mock(MCRUserDetail.class);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(existing);
            when(existing.getUserName()).thenReturn("alice");
            when(userDtoMapper.applyUpdate(existing, request, null)).thenReturn(existing);
            mgr.when(() -> MCRUserManager.listUsers(existing)).thenReturn(List.of());
            when(userDtoMapper.toDetail(existing, List.of())).thenReturn(detail);

            assertEquals(detail, userService.updateUser("alice", request));
            mgr.verify(() -> MCRUserManager.updateUser(existing));
        }
    }

    @Test
    void updateUserShouldRejectAttributeWithNullValue() {
        Map<String, List<String>> attributes = Map.of("orcid", Arrays.asList("a", null));

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, attributes, null, null));
    }

    @Test
    void updateUserShouldRejectValidUntilOutOfRange() {
        Instant validUntil = Instant.parse("+1000000000-01-01T00:00:00Z");

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, validUntil, null, null, null));
    }

    @Test
    void createUserShouldRejectAttributeWithoutValue() {
        Map<String, List<String>> attributes = new HashMap<>();
        attributes.put("orcid", null);
        MCRCreateUserRequest request =
            new MCRCreateUserRequest("alice", null, null, "secret", null, false, null, attributes, null, null);

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.exists("alice")).thenReturn(false);

            assertThrows(MCRUserValidationException.class, () -> userService.createUser(request));
            mgr.verify(() -> MCRUserManager.createUser(any()), never());
        }
    }

    @Test
    void createUserShouldRejectMissingRequest() {
        assertThrows(MCRUserValidationException.class, () -> userService.createUser(null));
        verifyNoInteractions(userDtoMapper);
    }

    @Test
    void updateUserShouldRejectMissingRequest() {
        assertThrows(MCRUserValidationException.class,
            () -> userService.updateUser("alice", (MCRUpdateUserRequest) null));
        verifyNoInteractions(userDtoMapper);
    }

    @Test
    void updateUserShouldRejectValidUntilAfterYear9999() {
        Instant validUntil = Instant.parse("+10000-01-01T00:00:00Z");

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, validUntil, null, null, null));
    }

    @Test
    void updateUserShouldRejectTooLongName() {
        String name = "x".repeat(256);

        assertUpdateRejected(new MCRUpdateUserRequest(name, null, null, null, false, null, null, null, null));
    }

    @Test
    void updateUserShouldRejectTooLongEmail() {
        String email = "a@" + "x".repeat(254);

        assertUpdateRejected(new MCRUpdateUserRequest(null, email, null, null, false, null, null, null, null));
    }

    @Test
    void updateUserShouldRejectNulInPasswordHint() {
        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, "a\u0000b", false, null, null, null, null));
    }

    @Test
    void updateUserShouldRejectMissingLocked() {
        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, null, null, null, null, null));
    }

    @Test
    void updateUserShouldRejectBlankAttributeName() {
        Map<String, List<String>> attributes = Map.of(" ", List.of("value"));

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, attributes, null, null));
    }

    @Test
    void updateUserShouldRejectTooLongAttributeName() {
        Map<String, List<String>> attributes = Map.of("x".repeat(129), List.of("value"));

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, attributes, null, null));
    }

    @Test
    void updateUserShouldRejectTooLongAttributeValue() {
        Map<String, List<String>> attributes = Map.of("orcid", List.of("x".repeat(256)));

        assertUpdateRejected(new MCRUpdateUserRequest(null, null, null, null, false, null, attributes, null, null));
    }

    @Test
    void createUserShouldRejectTooLongId() {
        MCRCreateUserRequest request = buildCreateUserRequest("x".repeat(256), "secret");

        assertThrows(MCRUserValidationException.class, () -> userService.createUser(request));
        verifyNoInteractions(userDtoMapper);
    }

    private void assertUpdateRejected(MCRUpdateUserRequest request) {
        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            assertThrows(MCRUserValidationException.class, () -> userService.updateUser("alice", request));
            mgr.verify(() -> MCRUserManager.updateUser(any()), never());
        }
        verifyNoInteractions(userDtoMapper);
    }

    private String updateAliceWithPasswordHint(String passwordHint, boolean keepPasswordHint) {
        MCRUpdateUserRequest request =
            new MCRUpdateUserRequest("Alice", null, null, passwordHint, false, null, null, null, null);
        MCRUser existing = mock(MCRUser.class);
        lenient().when(existing.getHint()).thenReturn("stored");

        try (MockedStatic<MCRUserManager> mgr = mockStatic(MCRUserManager.class)) {
            mgr.when(() -> MCRUserManager.getUser("alice")).thenReturn(existing);
            when(existing.getUserName()).thenReturn("alice");
            when(userDtoMapper.applyUpdate(eq(existing), any(MCRUpdateUserRequest.class), isNull()))
                .thenReturn(existing);

            userService.updateUser("alice", request, keepPasswordHint);

            ArgumentCaptor<MCRUpdateUserRequest> captor = ArgumentCaptor.forClass(MCRUpdateUserRequest.class);
            verify(userDtoMapper).applyUpdate(eq(existing), captor.capture(), isNull());
            assertEquals("Alice", captor.getValue().name());
            return captor.getValue().passwordHint();
        }
    }
}
