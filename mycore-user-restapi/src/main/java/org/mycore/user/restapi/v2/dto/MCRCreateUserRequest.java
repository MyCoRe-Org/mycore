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
 * Request body for creating a new user.
 *
 * <p>Attribute values are stored sorted and without duplicates, an attribute with an empty list of values is not
 * stored.
 *
 * @param id            the unique ID of the new user
 * @param name          the real name of the user
 * @param email         the email address of the user
 * @param password      the password of the user
 * @param passwordHint  a hint for the user in case the password is forgotten, or {@code null}
 * @param locked        whether the user should be locked initially, {@code false} if missing
 * @param validUntil    the date until the user is valid, or {@code null} if unlimited
 * @param attributes    the user attributes with all values of each name, or {@code null}
 * @param owner         the ID of the user that owns this user, or {@code null} if independent
 * @param roles         the roles to assign to the user, or {@code null}
 */
public record MCRCreateUserRequest(
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String id,
    String name,
    String email,
    @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String password,
    String passwordHint,
    boolean locked,
    Instant validUntil,
    Map<String, List<String>> attributes,
    String owner,
    List<String> roles
) {
}
