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

package org.mycore.user.restapi.v2.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Request body for updating an existing user.
 *
 * <p>All fields are required and will completely replace the existing user data, except for the password and the
 * password hint, which are kept if they are {@code null}.
 *
 * <p>Attribute values are stored sorted and without duplicates, an attribute with an empty list of values is
 * removed.
 *
 * @param name          the real name of the user
 * @param email         the email address of the user
 * @param password      the password of the user, or {@code null} to keep the current one
 * @param passwordHint  a hint for the user in case the password is forgotten, or {@code null} to keep the current one
 * @param locked        whether the user should be locked, must not be {@code null}
 * @param validUntil    the date until the user is valid, or {@code null} if unlimited
 * @param attributes    the user attributes with all values of each name, or {@code null}
 * @param owner         the ID of the user that owns this user, or {@code null} if independent
 * @param roles         the roles assigned to the user, or {@code null}
 */
public record MCRUpdateUserRequest(
    String name,
    String email,
    String password,
    String passwordHint,
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean locked,
    Instant validUntil,
    Map<String, List<String>> attributes,
    String owner,
    List<String> roles
) {
}
