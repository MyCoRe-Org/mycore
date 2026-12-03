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

import java.util.List;
import java.util.Optional;
import java.util.function.Function;

import org.mycore.common.MCRException;
import org.mycore.user.restapi.exception.MCRUserAlreadyExistsException;
import org.mycore.user.restapi.exception.MCRUserLockedException;
import org.mycore.user.restapi.exception.MCRUserNoLocalPasswordException;
import org.mycore.user.restapi.exception.MCRUserNotLocalException;
import org.mycore.user.restapi.exception.MCRUserNotFoundException;
import org.mycore.user.restapi.exception.MCRUserPasswordNotAllowedException;
import org.mycore.user.restapi.exception.MCRUserValidationException;
import org.mycore.user.restapi.exception.MCRUserWrongPasswordException;
import org.mycore.user.restapi.v2.dto.MCRChangePasswordRequest;
import org.mycore.user.restapi.v2.dto.MCRCreateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRSetPasswordRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserProfileRequest;
import org.mycore.user.restapi.v2.dto.MCRUpdateUserRequest;
import org.mycore.user.restapi.v2.dto.MCRUserDetail;
import org.mycore.user.restapi.v2.dto.MCRUserStandard;
import org.mycore.user.restapi.v2.dto.MCRUserSummary;
import org.mycore.user2.MCRRealmFactory;
import org.mycore.user2.MCRRoleManager;
import org.mycore.user2.MCRUser;
import org.mycore.user2.MCRUserManager;

/**
 * Service for user management operations in the REST layer.
 * <p>
 * Provides CRUD operations for users and supports different levels of detail
 * via separate view types ({@link MCRUserStandard}, {@link MCRUserDetail}, {@link MCRUserSummary}).
 */
public class MCRUserService {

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
     * @throws MCRUserPasswordNotAllowedException if the caller is not permitted to write the
     *         password
     */
    public MCRUserDetail createUser(MCRCreateUserRequest createUserRequest) {
        requireRequest(createUserRequest);
        validateCreateRequest(createUserRequest);
        MCRUser owner = Optional.ofNullable(createUserRequest.owner()).map(this::getUserOrThrow).orElse(null);
        MCRUser user = userDtoMapper.toDomain(createUserRequest, owner);
        try {
            MCRUserManager.createUser(user);
        } catch (MCRException e) {
            throw new MCRUserValidationException(e.getMessage(), e);
        }
        writePassword(user, createUserRequest.password());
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
     * <p>
     * If {@code updateUserRequest} carries a password, this only works for users in the
     * local realm.
     *
     * @param userId the ID of the user to update
     * @param updateUserRequest the request containing the updated user data
     * @return the updated user as a detailed view
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserNoLocalPasswordException if a password was given and the user is not in
     *         the local realm
     * @throws MCRUserPasswordNotAllowedException if a password was given and the caller is not
     *         permitted to write it
     * @throws MCRUserValidationException if the updated user data is invalid
     */
    public MCRUserDetail updateUser(String userId, MCRUpdateUserRequest updateUserRequest) {
        requireRequest(updateUserRequest);
        validateUpdateRequest(updateUserRequest);
        MCRUser user = getUserOrThrow(userId);
        if (updateUserRequest.password() != null) {
            requireLocalRealm(user);
        }
        MCRUser owner = Optional.ofNullable(updateUserRequest.owner()).map(this::getUserOrThrow).orElse(null);
        MCRUser updated = userDtoMapper.applyUpdate(user, updateUserRequest, owner);
        try {
            MCRUserManager.updateUser(updated);
        } catch (MCRException e) {
            throw new MCRUserValidationException(user.getUserName(), e.getMessage(), e);
        }
        if (updateUserRequest.password() != null) {
            writePassword(updated, updateUserRequest.password());
        }
        MCRUser fresh = getUserOrThrow(updated.getUserID());
        return userDtoMapper.toDetail(fresh, getOwns(fresh));
    }

    /**
     * Updates the profile of the user with the given ID.
     * <p>
     * This only works for users in the local realm. The profile of a user authenticated via an
     * external realm (LDAP, Shibboleth, CAS, ...) is managed by that realm.
     *
     * @param userId the ID of the user to update
     * @param updateUserRequest the request containing the updated profile data
     * @return the updated user as a detailed view
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserLockedException if the user is locked or disabled
     * @throws MCRUserNotLocalException if the user is not in the local realm
     * @throws MCRUserValidationException if the updated data is invalid
     * @see MCRUpdateUserProfileRequest
     */
    public MCRUserDetail updateUser(String userId, MCRUpdateUserProfileRequest updateUserRequest) {
        requireRequest(updateUserRequest);
        validateName(updateUserRequest.name());
        validateEmail(updateUserRequest.email());
        MCRUser user = getUserOrThrow(userId);
        requireNotLocked(user);
        if (!isInLocalRealm(user)) {
            throw new MCRUserNotLocalException(user.getUserID());
        }
        MCRUser updated = userDtoMapper.applyUpdate(user, updateUserRequest);
        try {
            MCRUserManager.updateUser(updated);
        } catch (MCRException e) {
            throw new MCRUserValidationException(userId, e.getMessage(), e);
        }
        MCRUser fresh = getUserOrThrow(updated.getUserID());
        return userDtoMapper.toDetail(fresh, getOwns(fresh));
    }

    /**
     * Sets the password of the user with the given ID.
     * <p>
     * This only works for users in the local realm. Setting a password for a user
     * authenticated via an external realm (LDAP, Shibboleth, CAS, ...) would silently do
     * nothing useful, since that realm's login flow never consults it.
     *
     * @param userId the ID of the user whose password should be set
     * @param setPasswordRequest the request containing the new password
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserNoLocalPasswordException if the user is not in the local realm
     * @throws MCRUserPasswordNotAllowedException if the caller is not permitted to write the
     *         password
     * @throws MCRUserValidationException if the new password is invalid
     */
    public void setPassword(String userId, MCRSetPasswordRequest setPasswordRequest) {
        requireRequest(setPasswordRequest);
        validatePassword(setPasswordRequest.newPassword());
        MCRUser user = getUserOrThrow(userId);
        requireLocalRealm(user);
        writePassword(user, setPasswordRequest.newPassword());
    }

    /**
     * Changes the password of the user with the given ID, verifying the current password first.
     * <p>
     * Unlike {@link #setPassword}, this requires proof of the current password rather than
     * relying on the caller already holding an administrative permission.
     *
     * @param userId the ID of the user whose password should be changed
     * @param changePasswordRequest the request containing the current and new password
     * @throws MCRUserNotFoundException if no user with the given ID exists
     * @throws MCRUserLockedException if the user is locked, disabled or expired
     * @throws MCRUserNoLocalPasswordException if the user is not in the local realm, or has no
     *         locally stored password to verify against
     * @throws MCRUserWrongPasswordException if the current password does not match
     * @throws MCRUserPasswordNotAllowedException if the caller is not permitted to write the
     *         password
     * @throws MCRUserValidationException if the current password is missing or the new password
     *         is invalid
     */
    public void changePassword(String userId, MCRChangePasswordRequest changePasswordRequest) {
        requireRequest(changePasswordRequest);
        // validate the request before verifying the old password, so malformed requests are
        // rejected right away instead of costing the login penalty of a failed password check
        if (changePasswordRequest.oldPassword() == null || changePasswordRequest.oldPassword().isEmpty()) {
            throw new MCRUserValidationException("oldPassword is required");
        }
        validatePassword(changePasswordRequest.newPassword());
        MCRUser user = getUserOrThrow(userId);
        requireNotLocked(user);
        requireLocalRealm(user);
        if (user.getHashType() == null) {
            throw new MCRUserNoLocalPasswordException(userId);
        }
        // checkPassword also returns null for expired users, which must not be reported as a
        // wrong password
        if (!user.loginAllowed()) {
            throw new MCRUserLockedException(userId);
        }
        if (MCRUserManager.checkPassword(user.getUserID(), changePasswordRequest.oldPassword()) == null) {
            throw new MCRUserWrongPasswordException(userId);
        }
        writePassword(user, changePasswordRequest.newPassword());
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

    private MCRUser getUserOrThrow(String userId) {
        return Optional.ofNullable(MCRUserManager.getUser(userId))
            .orElseThrow(() -> new MCRUserNotFoundException(userId));
    }

    /**
     * Rejects setting a local password for a user who is not in the local realm.
     * <p>
     * A stored hash is not a reliable signal for this: legacy or imported users of an
     * external realm may still carry one, which that realm's login flow never consults.
     *
     * @param user the user a password write is being attempted for
     * @throws MCRUserNoLocalPasswordException if the user is not in the local realm
     */
    private static void requireLocalRealm(MCRUser user) {
        if (!isInLocalRealm(user)) {
            throw new MCRUserNoLocalPasswordException(user.getUserID());
        }
    }

    private static boolean isInLocalRealm(MCRUser user) {
        return MCRRealmFactory.getLocalRealm().equals(user.getRealm());
    }

    /**
     * Rejects self-service modifications by a user who is locked or disabled, mirroring
     * the checks in {@code MCRUserServlet}.
     *
     * @param user the user attempting to modify their own account
     * @throws MCRUserLockedException if the user is locked or disabled
     */
    private static void requireNotLocked(MCRUser user) {
        if (user.isLocked() || user.isDisabled()) {
            throw new MCRUserLockedException(user.getUserID());
        }
    }

    /**
     * Writes the password of the given user.
     * <p>
     * {@link MCRUserManager#setPassword} signals a missing permission with a plain
     * {@link MCRException}; all input validation has already happened at this point.
     *
     * @param user the user whose password should be written
     * @param password the new password
     * @throws MCRUserPasswordNotAllowedException if the caller is not permitted to write the
     *         password
     */
    private static void writePassword(MCRUser user, String password) {
        try {
            MCRUserManager.setPassword(user, password);
        } catch (MCRException e) {
            throw new MCRUserPasswordNotAllowedException(user.getUserID(), e);
        }
    }

    private static void requireRequest(Object request) {
        if (request == null) {
            throw new MCRUserValidationException("request body is required");
        }
    }

    private static List<MCRUser> getOwns(MCRUser user) {
        return MCRUserManager.listUsers(user);
    }

    private static void validateCreateRequest(MCRCreateUserRequest request) {
        if (request.id() == null || request.id().isBlank()) {
            throw new MCRUserValidationException("id is required");
        }
        if (MCRUserManager.exists(request.id())) {
            throw new MCRUserAlreadyExistsException(request.id());
        }
        validatePassword(request.password());
        validateOwner(request.owner());
        validateRoles(request.roles());
        validateEmail(request.email());
    }

    private static void validateUpdateRequest(MCRUpdateUserRequest request) {
        if (request.password() != null) {
            validatePassword(request.password());
        }
        validateOwner(request.owner());
        validateRoles(request.roles());
        validateEmail(request.email());
    }

    private static void validatePassword(String password) {
        if (password == null || password.isBlank()) {
            throw new MCRUserValidationException("password is required");
        }
    }

    private static void validateName(String name) {
        if (name == null || name.isBlank()) {
            throw new MCRUserValidationException("name is required");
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
            if (MCRRoleManager.getRole(role) == null) {
                throw new MCRUserValidationException("role " + role + " does not exist");
            }
        }
    }

    private static void validateEmail(String email) {
        if (email != null && !email.contains("@")) {
            throw new MCRUserValidationException("email is invalid");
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
