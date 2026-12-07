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

/**
 * Standard view of a user containing the most relevant information.
 *
 * @param id            the unique ID of the user
 * @param name          the real name of the user
 * @param email         the email address of the user
 * @param locked        whether the user is locked
 * @param validUntil    the date until the user is valid, or {@code null} if unlimited
 * @param roles         the roles assigned to the user
 * @param owner         the ID of the user that owns this user, or {@code null} if independent
 * @param attributes    the user attributes with all values of each name, sorted, excluding system attributes
 */
public record MCRUserStandard(
    String id,
    String name,
    String email,
    boolean locked,
    Instant validUntil,
    List<String> roles,
    String owner,
    Map<String, List<String>> attributes
) {
}
