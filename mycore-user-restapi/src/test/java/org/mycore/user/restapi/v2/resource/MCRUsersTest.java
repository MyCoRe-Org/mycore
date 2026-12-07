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

package org.mycore.user.restapi.v2.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mycore.restapi.MCRRestConstants;
import org.mycore.test.MyCoReTest;
import org.mycore.user.restapi.exception.MCRUserNotFoundException;
import org.mycore.user.restapi.v2.MCRUserObjectMapper;
import org.mycore.user.restapi.v2.MCRUserService;
import org.mycore.user.restapi.v2.dto.MCRCreateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUserDetail;
import org.mycore.user.restapi.v2.dto.MCRUserStandard;
import org.mycore.user.restapi.v2.dto.MCRUserSummary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.fge.jsonpatch.JsonPatch;

import jakarta.ws.rs.BadRequestException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriBuilder;
import jakarta.ws.rs.core.UriInfo;

@MyCoReTest
@ExtendWith(MockitoExtension.class)
class MCRUsersTest {

    @Mock
    private MCRUserService userService;

    @Mock
    private ObjectMapper objectMapper;

    @Mock
    private UriInfo uriInfo;

    @Mock
    private ContainerRequestContext request;

    private MCRUsers resource;

    @BeforeEach
    void setUp() throws Exception {
        resource = new MCRUsers(userService, objectMapper);
        setField(resource, "uriInfo", uriInfo);
        setField(resource, "request", request);

        // default detail level
        lenient().when(request.getAcceptableMediaTypes()).thenReturn(List.of(MediaType.APPLICATION_JSON_TYPE));
    }

    @Test
    void createUserShouldReturn201WithLocation() throws Exception {
        MCRCreateUserRequest dto = buildCreateUserRequest("alice");
        MCRUserDetail detail = mock(MCRUserDetail.class);
        when(detail.id()).thenReturn("alice");
        when(userService.createUser(dto)).thenReturn(detail);
        when(uriInfo.getAbsolutePathBuilder()).thenReturn(UriBuilder.fromUri("http://localhost/api/v2/users"));

        Response response = resource.createUser(dto);

        assertEquals(201, response.getStatus());
        assertTrue(response.getLocation().toString().endsWith("/alice"));
    }

    @Test
    void getUserShouldCallGetStandardWhenNoDetailLevel() {
        MCRUserStandard standard = mock(MCRUserStandard.class);
        when(userService.getUserStandard("alice")).thenReturn(standard);

        Response response = resource.getUser("alice");

        assertEquals(200, response.getStatus());
        verify(userService).getUserStandard("alice");
    }

    @Test
    void getUserShouldCallGetSummaryWhenDetailLevelIsSummary() {
        MCRUserSummary summary = mock(MCRUserSummary.class);
        when(userService.getUserSummary("alice")).thenReturn(summary);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(buildMediaType("SUMMARY")));

        Response response = resource.getUser("alice");

        assertEquals(200, response.getStatus());
        verify(userService).getUserSummary("alice");
    }

    @Test
    void getUserShouldCallGetDetailWhenDetailLevelIsDetailed() {
        MCRUserDetail detail = mock(MCRUserDetail.class);
        when(userService.getUserDetail("alice")).thenReturn(detail);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(buildMediaType("DETAILED")));

        Response response = resource.getUser("alice");

        assertEquals(200, response.getStatus());
        verify(userService).getUserDetail("alice");
    }

    @Test
    void listUsersShouldCallListStandardWithCorrectFilter() {
        MCRUserService.MCRUserPage<MCRUserStandard> page = new MCRUserService.MCRUserPage<>(List.of(), 0);
        when(userService.listStandard(any(), eq(0), eq(100))).thenReturn(page);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(MediaType.APPLICATION_JSON_TYPE));

        Response response = resource.listUsers("alice*", "John*", "*@example.com", "local", 0, 100);

        assertEquals(200, response.getStatus());
        verify(userService).listStandard(
            eq(new MCRUserService.MCRUserFilter("alice*", "local", "John*", "*@example.com")),
            eq(0), eq(100)
        );
    }

    @Test
    void listUsersShouldReturnTotalCountHeader() {
        MCRUserService.MCRUserPage<MCRUserStandard> page = new MCRUserService.MCRUserPage<>(List.of(), 42);
        when(userService.listStandard(any(), eq(0), eq(100))).thenReturn(page);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(MediaType.APPLICATION_JSON_TYPE));

        Response response = resource.listUsers(null, null, null, null, 0, 100);

        assertEquals("42", response.getHeaderString(MCRRestConstants.HEADER_X_TOTAL_COUNT));
    }

    @Test
    void listUsersShouldCallListSummaryWhenDetailLevelIsSummary() {
        MCRUserService.MCRUserPage<MCRUserSummary> page = new MCRUserService.MCRUserPage<>(List.of(), 0);
        when(userService.listSummary(any(), eq(0), eq(100))).thenReturn(page);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(buildMediaType("SUMMARY")));

        Response response = resource.listUsers(null, null, null, null, 0, 100);

        assertEquals(200, response.getStatus());
        verify(userService).listSummary(any(), eq(0), eq(100));
    }

    @Test
    void listUsersShouldCallListDetailWhenDetailLevelIsDetailed() {
        MCRUserService.MCRUserPage<MCRUserDetail> page = new MCRUserService.MCRUserPage<>(List.of(), 0);
        when(userService.listDetail(any(), eq(0), eq(100))).thenReturn(page);
        when(request.getAcceptableMediaTypes()).thenReturn(List.of(buildMediaType("DETAILED")));

        Response response = resource.listUsers(null, null, null, null, 0, 100);

        assertEquals(200, response.getStatus());
        verify(userService).listDetail(any(), eq(0), eq(100));
    }

    @Test
    void updateUserShouldReturn204() {
        MCRUpdateUserRequest dto = buildUpdateUserRequest();
        Response response = resource.updateUser("alice", dto);

        assertEquals(204, response.getStatus());
        verify(userService).updateUser("alice", dto);
    }

    @Test
    void updateUserShouldKeepPasswordHintWhenMissing() {
        when(userService.getPasswordHint("alice")).thenReturn("hint");
        MCRUpdateUserRequest dto = new MCRUpdateUserRequest("Bob", null, null, null, false, null, Map.of(), null,
            List.of());

        resource.updateUser("alice", dto);

        ArgumentCaptor<MCRUpdateUserRequest> captor = ArgumentCaptor.forClass(MCRUpdateUserRequest.class);
        verify(userService).updateUser(eq("alice"), captor.capture());
        assertEquals("Bob", captor.getValue().name());
        assertEquals("hint", captor.getValue().passwordHint());
    }

    @Test
    void updateUserShouldReplacePasswordHint() {
        MCRUpdateUserRequest dto = new MCRUpdateUserRequest("Bob", null, null, "new hint", false, null, Map.of(),
            null, List.of());

        resource.updateUser("alice", dto);

        verify(userService).updateUser("alice", dto);
        verify(userService, never()).getPasswordHint(any());
    }

    @Test
    void updateUserShouldThrowNotFoundWhenUserMissing() {
        when(userService.getPasswordHint("nobody")).thenThrow(new MCRUserNotFoundException("nobody"));

        assertThrows(NotFoundException.class, () -> resource.updateUser("nobody", buildUpdateUserRequest()));
    }

    @Test
    void updateUserShouldThrowBadRequestWhenBodyNull() {
        assertThrows(BadRequestException.class, () -> resource.updateUser("alice", null));
        verify(userService, never()).updateUser(any(), any(MCRUpdateUserRequest.class));
    }

    @Test
    void patchUserShouldReturn204() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null, "[{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"Bob\"}]");

        assertEquals("Bob", request.name());
    }

    @Test
    void deleteUserShouldReturn204() {
        Response response = resource.deleteUser("alice");

        assertEquals(204, response.getStatus());
        verify(userService).deleteUser("alice");
    }

    @Test
    void patchUserShouldKeepPasswordHint() throws Exception {
        MCRUpdateUserRequest request = patchAlice("hint", "[{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"Bob\"}]");

        assertEquals("Bob", request.name());
        assertEquals("hint", request.passwordHint());
    }

    @Test
    void patchUserShouldReplacePasswordHint() throws Exception {
        MCRUpdateUserRequest request =
            patchAlice("hint", "[{\"op\":\"replace\",\"path\":\"/passwordHint\",\"value\":\"new hint\"}]");

        assertEquals("Alice", request.name());
        assertEquals("new hint", request.passwordHint());
    }

    @Test
    void patchUserShouldReplacePasswordHintWhenNoneIsSet() throws Exception {
        MCRUpdateUserRequest request =
            patchAlice(null, "[{\"op\":\"replace\",\"path\":\"/passwordHint\",\"value\":\"new hint\"}]");

        assertEquals("new hint", request.passwordHint());
    }

    @Test
    void patchUserShouldRemovePasswordHint() throws Exception {
        MCRUpdateUserRequest request = patchAlice("hint", "[{\"op\":\"remove\",\"path\":\"/passwordHint\"}]");

        assertNull(request.passwordHint());
    }

    @Test
    void patchUserShouldReplaceEmptyEmail() throws Exception {
        MCRUpdateUserRequest request =
            patchAlice(null, "[{\"op\":\"replace\",\"path\":\"/email\",\"value\":\"alice@example.org\"}]");

        assertEquals("alice@example.org", request.email());
    }

    @Test
    void patchUserShouldIgnoreRemoveOfEmptyEmail() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null, "[{\"op\":\"remove\",\"path\":\"/email\"}]");

        assertNull(request.email());
    }

    @Test
    void patchUserShouldAcceptTestOfDetailedView() throws Exception {
        String detail = MCRUserObjectMapper.INSTANCE.writeValueAsString(alice());
        MCRUpdateUserRequest request = patchAlice("hint", "[{\"op\":\"test\",\"path\":\"\",\"value\":" + detail
            + "},{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"Bob\"}]");

        assertEquals("Bob", request.name());
        assertEquals("hint", request.passwordHint());
    }

    @Test
    void patchUserShouldKeepPasswordHintWhenReplacingWholeDocument() throws Exception {
        MCRUpdateUserRequest request = patchAlice("hint",
            "[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"name\":\"Bob\",\"locked\":false}}]");

        assertEquals("Bob", request.name());
        assertEquals("hint", request.passwordHint());
    }

    @Test
    void patchUserShouldAllowReadingPasswordHintSetByPatch() throws Exception {
        MCRUpdateUserRequest request = patchAlice("hint", "[{\"op\":\"add\",\"path\":\"/passwordHint\",\"value\":\"x\"},"
            + "{\"op\":\"test\",\"path\":\"/passwordHint\",\"value\":\"x\"}]");

        assertEquals("x", request.passwordHint());
    }

    @Test
    void patchUserShouldNotExposePasswordHintToCopy() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"copy\",\"from\":\"/passwordHint\",\"path\":\"/name\"}]");
    }

    @Test
    void patchUserShouldNotExposePasswordHintToTest() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"test\",\"path\":\"/passwordHint\",\"value\":\"hint\"}]");
    }

    @Test
    void patchUserShouldRejectNullDocument() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"replace\",\"path\":\"\",\"value\":null}]");
    }

    @Test
    void patchUserShouldThrowBadRequestWhenPatchNull() {
        assertThrows(BadRequestException.class, () -> resource.patchUser("alice", null));
    }

    @Test
    void patchUserShouldRejectReplaceOfId() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"replace\",\"path\":\"/id\",\"value\":\"bob\"}]");
    }

    @Test
    void patchUserShouldRejectRemoveOfOwns() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"remove\",\"path\":\"/owns\"}]");
    }

    @Test
    void patchUserShouldRejectUnknownField() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"add\",\"path\":\"/realName\",\"value\":\"Alice\"}]");
    }

    @Test
    void patchUserShouldRejectMoveFromId() throws Exception {
        BadRequestException exception =
            assertPatchAliceRejected("[{\"op\":\"move\",\"from\":\"/id\",\"path\":\"/name\"}]");

        assertEquals("Operation move on /id is not allowed", exception.getCause().getMessage());
    }

    @Test
    void patchUserShouldRejectWholeDocumentWithChangedId() throws Exception {
        assertPatchAliceRejected(
            "[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"id\":\"bob\",\"name\":\"Bob\",\"locked\":false}}]");
    }

    @Test
    void patchUserShouldRejectWholeDocumentWithUnknownField() throws Exception {
        assertPatchAliceRejected(
            "[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"realName\":\"Bob\",\"locked\":false}}]");
    }

    @Test
    void patchUserShouldAcceptWholeDocumentWithUnchangedReadOnlyFields() throws Exception {
        ObjectNode detail = MCRUserObjectMapper.INSTANCE.valueToTree(alice());
        detail.put("name", "Bob");
        MCRUpdateUserRequest request =
            patchAlice("hint", "[{\"op\":\"replace\",\"path\":\"\",\"value\":" + detail + "}]");

        assertEquals("Bob", request.name());
    }

    @Test
    void patchUserShouldIgnoreLastLoginAndOwnsInWholeDocument() throws Exception {
        MCRUserDetail detail = new MCRUserDetail("alice", "Alice", null, Instant.parse("2026-12-03T10:00:00Z"), false,
            null, Map.of(), null, List.of(), List.of("u1", "u2"));
        String value = "{\"id\":\"alice\",\"name\":\"Bob\",\"lastLogin\":\"2026-12-01T08:00:00.000Z\","
            + "\"locked\":false,\"owns\":[\"u2\"]}";
        MCRUpdateUserRequest request =
            patchUser(detail, "hint", "[{\"op\":\"replace\",\"path\":\"\",\"value\":" + value + "}]");

        assertEquals("Bob", request.name());
        assertEquals("hint", request.passwordHint());
    }

    @Test
    void patchUserShouldRejectReplaceOfLastLogin() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"replace\",\"path\":\"/lastLogin\",\"value\":\"2026-12-01T08:00:00Z\"}]");
    }

    @Test
    void patchUserShouldRejectPassword() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"add\",\"path\":\"/password\",\"value\":null}]");
    }

    @Test
    void patchUserShouldRejectWholeDocumentWithPassword() throws Exception {
        assertPatchAliceRejected(
            "[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"name\":\"Bob\",\"locked\":false,\"password\":null}}]");
    }

    @Test
    void patchUserShouldRejectRemoveOfWholeDocument() throws Exception {
        BadRequestException exception = assertPatchAliceRejected("[{\"op\":\"remove\",\"path\":\"\"}]");

        assertEquals("Operation remove on \"\" is not allowed", exception.getCause().getMessage());
    }

    @Test
    void patchUserShouldRejectTestOfEmptyEmail() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"test\",\"path\":\"/email\",\"value\":null}]");
    }

    @Test
    void patchUserShouldRejectRemoveOfLocked() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"remove\",\"path\":\"/locked\"}]");
    }

    @Test
    void patchUserShouldRejectNullLocked() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"replace\",\"path\":\"/locked\",\"value\":null}]");
    }

    @Test
    void patchUserShouldRejectMoveFromLocked() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"move\",\"from\":\"/locked\",\"path\":\"/name\"}]");
    }

    @Test
    void patchUserShouldRejectWholeDocumentWithoutLocked() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"name\":\"Bob\"}}]");
    }

    @Test
    void patchUserShouldAcceptWholeDocumentWithNullId() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null,
            "[{\"op\":\"replace\",\"path\":\"\",\"value\":{\"id\":null,\"name\":\"Bob\",\"locked\":true}}]");

        assertEquals("Bob", request.name());
        assertTrue(request.locked());
    }

    @Test
    void patchUserShouldAllowCopyFromId() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null, "[{\"op\":\"copy\",\"from\":\"/id\",\"path\":\"/name\"}]");

        assertEquals("alice", request.name());
    }

    @Test
    void patchUserShouldAllowTestOfId() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null, "[{\"op\":\"test\",\"path\":\"/id\",\"value\":\"alice\"},"
            + "{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"Bob\"}]");

        assertEquals("Bob", request.name());
    }

    @Test
    void patchUserShouldThrowNotFoundWhenUserMissing() throws Exception {
        when(userService.getPatchSource("nobody")).thenThrow(new MCRUserNotFoundException("nobody"));
        JsonPatch patch = MCRUserObjectMapper.INSTANCE.readValue(
            "[{\"op\":\"replace\",\"path\":\"/name\",\"value\":\"Bob\"}]", JsonPatch.class);
        MCRUsers patchResource = new MCRUsers(userService, MCRUserObjectMapper.INSTANCE);

        assertThrows(NotFoundException.class, () -> patchResource.patchUser("nobody", patch));
    }

    @Test
    void patchUserShouldAddValueToAttribute() throws Exception {
        MCRUserDetail detail = new MCRUserDetail("alice", "Alice", null, null, false, null,
            Map.of("id_orcid", List.of("0000-0001")), null, List.of(), List.of());
        MCRUpdateUserRequest request = patchUser(detail, null,
            "[{\"op\":\"add\",\"path\":\"/attributes/id_orcid/-\",\"value\":\"0000-0002\"}]");

        assertEquals(Map.of("id_orcid", List.of("0000-0001", "0000-0002")), request.attributes());
    }

    @Test
    void patchUserShouldRemoveValueOfAttribute() throws Exception {
        MCRUserDetail detail = new MCRUserDetail("alice", "Alice", null, null, false, null,
            Map.of("id_orcid", List.of("0000-0001", "0000-0002"), "foo", List.of("bar")), null, List.of(),
            List.of());
        MCRUpdateUserRequest request =
            patchUser(detail, null, "[{\"op\":\"remove\",\"path\":\"/attributes/id_orcid/0\"}]");

        assertEquals(Map.of("id_orcid", List.of("0000-0002"), "foo", List.of("bar")), request.attributes());
    }

    @Test
    void patchUserShouldAllowRemovingLastValueOfAttribute() throws Exception {
        MCRUserDetail detail = new MCRUserDetail("alice", "Alice", null, null, false, null,
            Map.of("id_orcid", List.of("0000-0001")), null, List.of(), List.of());
        MCRUpdateUserRequest request =
            patchUser(detail, null, "[{\"op\":\"remove\",\"path\":\"/attributes/id_orcid/0\"}]");

        assertEquals(Map.of("id_orcid", List.of()), request.attributes());
    }

    @Test
    void patchUserShouldAddAttribute() throws Exception {
        MCRUpdateUserRequest request = patchAlice(null,
            "[{\"op\":\"add\",\"path\":\"/attributes/foo\",\"value\":[\"bar\"]}]");

        assertEquals(Map.of("foo", List.of("bar")), request.attributes());
    }

    @Test
    void patchUserShouldRejectSingleValuedAttribute() throws Exception {
        assertPatchAliceRejected("[{\"op\":\"add\",\"path\":\"/attributes/foo\",\"value\":\"bar\"}]");
    }

    private static MCRUserDetail alice() {
        return new MCRUserDetail("alice", "Alice", null, null, false, null, Map.of(), null, List.of(), List.of());
    }

    private MCRUpdateUserRequest patchAlice(String passwordHint, String patchJson) throws Exception {
        return patchUser(alice(), passwordHint, patchJson);
    }

    private MCRUpdateUserRequest patchUser(MCRUserDetail detail, String passwordHint, String patchJson)
        throws Exception {
        when(userService.getPatchSource("alice"))
            .thenReturn(new MCRUserService.MCRUserPatchSource(detail, passwordHint));
        JsonPatch patch = MCRUserObjectMapper.INSTANCE.readValue(patchJson, JsonPatch.class);

        Response response = new MCRUsers(userService, MCRUserObjectMapper.INSTANCE).patchUser("alice", patch);

        assertEquals(204, response.getStatus());
        ArgumentCaptor<MCRUpdateUserRequest> captor = ArgumentCaptor.forClass(MCRUpdateUserRequest.class);
        verify(userService).updateUser(eq("alice"), captor.capture());
        return captor.getValue();
    }

    private BadRequestException assertPatchAliceRejected(String patchJson) throws Exception {
        when(userService.getPatchSource("alice"))
            .thenReturn(new MCRUserService.MCRUserPatchSource(alice(), "hint"));
        JsonPatch patch = MCRUserObjectMapper.INSTANCE.readValue(patchJson, JsonPatch.class);
        MCRUsers patchResource = new MCRUsers(userService, MCRUserObjectMapper.INSTANCE);

        BadRequestException exception =
            assertThrows(BadRequestException.class, () -> patchResource.patchUser("alice", patch));
        verify(userService, never()).updateUser(any(), any(MCRUpdateUserRequest.class));
        return exception;
    }

    @Test
    void createUserShouldEncodeIdInLocation() throws Exception {
        MCRCreateUserRequest dto = buildCreateUserRequest("a{b} c");
        MCRUserDetail detail = mock(MCRUserDetail.class);
        when(detail.id()).thenReturn("a{b} c");
        when(userService.createUser(dto)).thenReturn(detail);
        when(uriInfo.getAbsolutePathBuilder()).thenReturn(UriBuilder.fromUri("http://localhost/api/v2/users"));

        Response response = resource.createUser(dto);

        assertEquals("http://localhost/api/v2/users/a%7Bb%7D%20c", response.getLocation().toString());
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private MediaType buildMediaType(String detailLevel) {
        return new MediaType("application", "json", Map.of("detail", detailLevel));
    }

    private MCRUpdateUserRequest buildUpdateUserRequest() {
        return new MCRUpdateUserRequest(null, null, null, null, false,
            null, Map.of(), null, List.of());
    }

    private MCRCreateUserRequest buildCreateUserRequest(String name) {
        return new MCRCreateUserRequest(name, null, null, null,
            null, false, null, Map.of(), null, List.of());
    }
}
