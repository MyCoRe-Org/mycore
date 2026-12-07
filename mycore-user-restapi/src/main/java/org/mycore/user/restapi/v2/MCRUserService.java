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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.mycore.common.MCRException;
import org.mycore.user.restapi.exception.MCRUserAlreadyExistsException;
import org.mycore.user.restapi.exception.MCRUserNotFoundException;
import org.mycore.user.restapi.exception.MCRUserValidationException;
import org.mycore.user.restapi.v2.dto.MCRCreateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUserDetail;
import org.mycore.user.restapi.v2.dto.MCRUserStandard;
import org.mycore.user.restapi.v2.dto.MCRUserSummary;
import org.mycore.user2.MCRRole;
import org.mycore.user2.MCRRoleManager;
import org.mycore.user2.MCRUser;
import org.mycore.user2.MCRUserManager;

/**
 * Service for user management operations in the REST layer.
 *
 * <p>Provides CRUD operations for users and supports different levels of detail
 * via separate view types ({@link MCRUserStandard}, {@link MCRUserDetail}, {@link MCRUserSummary}).
 */
public class MCRUserService {

    private static final Instant MIN_VALID_UNTIL = Instant.parse("0001-01-01T00:00:00Z");

    private static final Instant MAX_VALID_UNTIL = Instant.parse("9999-12-31T23:59:59.999Z");

    private static final int MAX_TEXT_LENGTH = 255;

    private static final int MAX_ATTRIBUTE_NAME_LENGTH = 128;

    private final MCRUserDtoMapper userDtoMapper;

    /**
     * Creates a new instance with the given mapper.
     *
     * @param userDtoMapper the user DTO mapper
     */
    public MCRUserService(MCRUserDtoMapper userDtoMapper) {
        this.userDtoMapper = userDtoMapper;
    }

    /**
     * Returns the singleton instance of {@code MCRUserService}.
     *
     * @return the user service instance
     */
    public static MCRUserService obtainInstance() {
        return LazyInstanceHolder.SHARED_INSTANCE;
    }

    /**
     * Returns a new instance of {@code MCRUserService}.
     *
     * @return the user service instance
     */
    public static MCRUserService createInstance() {
        return new MCRUserService(new MCRUserDtoMapper());
    }

    /**
     * Creates a new user.
     *
     * @param createUserRequest the request containing the user data
     * @return the created user as a detailed view
     * @throws MCRUserAlreadyExistsException if a user with the given ID already exists
     * @throws MCRUserValidationException if the user data is invalid
     */
    public MCRUserDetail createUser(MCRCreateUserRequest createUserRequest) {
        requireRequest(createUserRequest);
        validateCreateRequest(createUserRequest);
        MCRUser owner = Optional.ofNullable(createUserRequest.owner()).map(this::getUserOrThrow).orElse(null);
        MCRUser user = userDtoMapper.toDomain(createUserRequest, owner);
        try {
            MCRUserManager.createUser(user);
            MCRUserManager.setPassword(user, createUserRequest.password());
        } catch (MCRException e) {
            throw new MCRUserValidationException(e.getMessage(), e);
        }
        MCRUser created = getUserOrThrow(createUserRequest.id());
        return userDtoMapper.toDetail(created, getOwns(created));
    }

    /**
     * Returns a summary view of the user with the given ID.
     *
     * @param userId the ID of the user
     * @return a summary view of the user
     * @throws MCRUserNotFoundException if no user with the given ID exists
     */
    public MCRUserSummary getUserSummary(String userId) {
        return userDtoMapper.toSummary(getUserOrThrow(userId));
    }

    /**
     * Returns a detailed view of the user with the given ID.
     *
     * @param userId the ID of the user
     * @return a detailed view of the user
     * @throws MCRUserNotFoundException if no user with the given ID exists
     */
    public MCRUserDetail getUserDetail(String userId) {
        MCRUser user = getUserOrThrow(userId);
        return userDtoMapper.toDetail(user, getOwns(user));
    }

    /**
     * Returns a standard view of the user with the given ID.
     *
     * @param userId the ID of the user
     * @return a standard view of the user
     * @throws MCRUserNotFoundException if no user with the given ID exists
     */
    public MCRUserStandard getUserStandard(String userId) {
        return userDtoMapper.toStandard(getUserOrThrow(userId));
    }

    /**
     * Returns the data of the user with the given ID that a JSON patch is applied to.
     *
     * @param userId the ID of the user
     * @return the detailed view of the user together with its password hint
     * @throws MCRUserNotFoundException if no user with the given ID exists
     */
    public MCRUserPatchSource getPatchSource(String userId) {
        MCRUser user = getUserOrThrow(userId);
        return new MCRUserPatchSource(userDtoMapper.toDetail(user, getOwns(user)), user.getHint());
    }

    /**
     * Returns a paginated standard view of users matching the given filter.
     *
     * @param filter the filter criteria, may contain null values
     * @param offset the index of the first result to return
     * @param limit the maximum number of results to return
     * @return a paginated list of matching users as standard views
     */
    public MCRUserPage<MCRUserStandard> listStandard(MCRUserFilter filter, int offset, int limit) {
        return listPage(filter, offset, limit, userDtoMapper::toStandard);
    }

    /**
     * Returns a paginated detailed view of users matching the given filter.
     *
     * @param filter the filter criteria, may contain null values
     * @param offset the index of the first result to return
     * @param limit the maximum number of results to return
     * @return a paginated list of matching users as detailed views
     */
    public MCRUserPage<MCRUserDetail> listDetail(MCRUserFilter filter, int offset, int limit) {
        return listPage(filter, offset, limit, user -> userDtoMapper.toDetail(user, getOwns(user)));
    }

    /**
     * Returns a paginated summary view of users matching the given filter.
     *
     * @param filter the filter criteria, may contain null values
     * @param offset the index of the first result to return
     * @param limit the maximum number of results to return
     * @return a paginated list of matching users as summary views
     */
    public MCRUserPage<MCRUserSummary> listSummary(MCRUserFilter filter, int offset, int limit) {
        return listPage(filter, offset, limit, userDtoMapper::toSummary);
    }

    /**
     * Updates the user with the given ID.
     *
     * @param userId the ID of the user to update
     * @param updateUserRequest the request containing the updated user data
     * @return the updated user as a detailed view
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserValidationException if the updated user data is invalid
     */
    public MCRUserDetail updateUser(String userId, MCRUpdateUserRequest updateUserRequest) {
        return updateUser(userId, updateUserRequest, false);
    }

    /**
     * Updates the user with the given ID.
     *
     * @param userId the ID of the user to update
     * @param updateUserRequest the request containing the updated user data
     * @param keepPasswordHint whether a password hint of {@code null} keeps the stored hint instead of removing it
     * @return the updated user as a detailed view
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserValidationException if the updated user data is invalid
     */
    public MCRUserDetail updateUser(String userId, MCRUpdateUserRequest updateUserRequest, boolean keepPasswordHint) {
        requireRequest(updateUserRequest);
        validateUpdateRequest(updateUserRequest);
        MCRUser user = getUserOrThrow(userId);
        MCRUpdateUserRequest request = keepPasswordHint && updateUserRequest.passwordHint() == null
            ? withPasswordHint(updateUserRequest, user.getHint()) : updateUserRequest;
        MCRUser owner = Optional.ofNullable(request.owner()).map(this::getUserOrThrow).orElse(null);
        MCRUser updated = userDtoMapper.applyUpdate(user, request, owner);
        try {
            MCRUserManager.updateUser(updated);
            if (request.password() != null) {
                MCRUserManager.setPassword(updated, request.password());
            }
        } catch (MCRException e) {
            throw new MCRUserValidationException(user.getUserName(), e.getMessage(), e);
        }
        MCRUser fresh = getUserOrThrow(updated.getUserName());
        return userDtoMapper.toDetail(fresh, getOwns(fresh));
    }

    /**
     * Deletes the user with the given ID.
     *
     * @param userId the ID of the user to delete
     * @throws MCRUserNotFoundException if no user with the given ID exists
     */
    public void deleteUser(String userId) {
        getUserOrThrow(userId);
        MCRUserManager.deleteUser(userId);
    }

    private <T> MCRUserPage<T> listPage(MCRUserFilter filter, int offset, int limit, Function<MCRUser, T> mapper) {
        List<MCRUser> users =
            MCRUserManager.listUsers(filter.idPattern, filter.realm, filter.namePattern, filter.mailPattern, null, null,
                offset, limit);
        List<T> page = users.stream().map(mapper).toList();
        long size = MCRUserManager.countUsers(filter.idPattern, filter.realm, filter.namePattern, filter.mailPattern);
        return new MCRUserPage<>(page, size);
    }

    private static MCRUpdateUserRequest withPasswordHint(MCRUpdateUserRequest request, String passwordHint) {
        return new MCRUpdateUserRequest(request.name(), request.email(), request.password(), passwordHint,
            request.locked(), request.validUntil(), request.attributes(), request.owner(), request.roles());
    }

    private MCRUser getUserOrThrow(String userId) {
        return Optional.ofNullable(MCRUserManager.getUser(userId))
            .orElseThrow(() -> new MCRUserNotFoundException(userId));
    }

    private static List<MCRUser> getOwns(MCRUser user) {
        return MCRUserManager.listUsers(user);
    }

    private static void requireRequest(Object request) {
        if (request == null) {
            throw new MCRUserValidationException("request body is required");
        }
    }

    private static void validateCreateRequest(MCRCreateUserRequest request) {
        if (request.id() == null || request.id().isBlank()) {
            throw new MCRUserValidationException("id is required");
        }
        validateText("id", request.id(), MAX_TEXT_LENGTH);
        if (MCRUserManager.exists(request.id())) {
            throw new MCRUserAlreadyExistsException(request.id());
        }
        validatePassword(request.password());
        validateText("name", request.name(), MAX_TEXT_LENGTH);
        validateText("passwordHint", request.passwordHint(), MAX_TEXT_LENGTH);
        validateOwner(request.owner());
        validateRoles(request.roles());
        validateEmail(request.email());
        validateAttributes(request.attributes());
        validateValidUntil(request.validUntil());
    }

    private static void validateUpdateRequest(MCRUpdateUserRequest request) {
        if (request.locked() == null) {
            throw new MCRUserValidationException("locked is required");
        }
        if (request.password() != null) {
            validatePassword(request.password());
        }
        validateText("name", request.name(), MAX_TEXT_LENGTH);
        validateText("passwordHint", request.passwordHint(), MAX_TEXT_LENGTH);
        validateOwner(request.owner());
        validateRoles(request.roles());
        validateEmail(request.email());
        validateAttributes(request.attributes());
        validateValidUntil(request.validUntil());
    }

    private static void validatePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new MCRUserValidationException("password is required");
        }
    }

    private static void validateOwner(String id) {
        if (id != null && !MCRUserManager.exists(id)) {
            throw new MCRUserValidationException("user " + id + " (owner) does not exist");
        }
    }

    private static void validateRoles(List<String> roles) {
        if (roles == null) {
            return;
        }
        for (String role : roles) {
            if (role == null || role.isBlank()) {
                throw new MCRUserValidationException("role must not be empty");
            }
            if (getRole(role) == null) {
                throw new MCRUserValidationException("role " + role + " does not exist");
            }
        }
    }

    private static MCRRole getRole(String role) {
        try {
            return MCRRoleManager.getRole(role);
        } catch (IllegalArgumentException e) {
            throw new MCRUserValidationException("role " + role + " is invalid", e);
        }
    }

    private static void validateAttributes(Map<String, List<String>> attributes) {
        if (attributes == null) {
            return;
        }
        attributes.forEach((name, values) -> {
            if (name.isBlank()) {
                throw new MCRUserValidationException("attribute name must not be empty");
            }
            validateText("attribute name", name, MAX_ATTRIBUTE_NAME_LENGTH);
            if (values == null) {
                throw new MCRUserValidationException("attribute " + name + " must have a list of values");
            }
            for (String value : values) {
                if (value == null) {
                    throw new MCRUserValidationException("attribute " + name + " must not have a null value");
                }
                validateText("attribute " + name, value, MAX_TEXT_LENGTH);
            }
        });
    }

    private static void validateValidUntil(Instant validUntil) {
        if (validUntil != null && (validUntil.isBefore(MIN_VALID_UNTIL) || validUntil.isAfter(MAX_VALID_UNTIL))) {
            throw new MCRUserValidationException("validUntil is out of range");
        }
    }

    private static void validateEmail(String email) {
        if (email != null && !email.contains("@")) {
            throw new MCRUserValidationException("email is invalid");
        }
        validateText("email", email, MAX_TEXT_LENGTH);
    }

    private static void validateText(String field, String value, int maxLength) {
        if (value == null) {
            return;
        }
        if (value.length() > maxLength) {
            throw new MCRUserValidationException(field + " must not be longer than " + maxLength + " characters");
        }
        if (value.indexOf('\u0000') >= 0) {
            throw new MCRUserValidationException(field + " must not contain NUL characters");
        }
    }

    private static final class LazyInstanceHolder {
        private static final MCRUserService SHARED_INSTANCE = createInstance();
    }

    /**
     * Filter criteria for user search queries.
     * All fields support wildcards: * for any sequence of characters, ? for a single character.
     * Any field may be null to indicate no filtering on that field.
     *
     * @param idPattern  a wildcard pattern for the login userid
     * @param realm the realm the user belongs to
     * @param namePattern  a wildcard pattern for the person's real name
     * @param mailPattern  a wildcard pattern for the person's email address
     */
    public record MCRUserFilter(
        String idPattern,
        String realm,
        String namePattern,
        String mailPattern
    ) {
    }

    /**
     * A paginated result containing a subset of users along with pagination metadata.
     *
     * @param users  the list of users on the current page
     * @param total  the total number of matching users across all pages
     * @param <T>    the user view type, e.g. {@link MCRUserStandard}, {@link MCRUserDetail},
     *               or {@link MCRUserSummary}
     */
    public record MCRUserPage<T>(
        List<T> users,
        long total
    ) {
    }

    /**
     * The data of a user that a JSON patch is applied to.
     *
     * @param user the detailed view of the user
     * @param passwordHint the password hint, which is not part of the detailed view
     */
    public record MCRUserPatchSource(
        MCRUserDetail user,
        String passwordHint
    ) {
    }

}
