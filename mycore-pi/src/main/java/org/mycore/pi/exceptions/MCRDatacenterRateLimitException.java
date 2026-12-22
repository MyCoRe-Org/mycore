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


package org.mycore.pi.exceptions;

import java.io.Serial;
import java.time.Duration;
import java.util.Optional;

/**
 * Thrown if a datacenter rejects a request because of a rate limit or an exceeded quota. The request may succeed
 * if it is repeated later.
 */
public class MCRDatacenterRateLimitException extends MCRDatacenterException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Duration retryAfter;

    /**
     * Creates a new instance.
     *
     * @param message the detail message
     */
    public MCRDatacenterRateLimitException(String message) {
        this(message, null);
    }

    /**
     * Creates a new instance.
     *
     * @param message the detail message
     * @param retryAfter the time the datacenter asked to wait before the next request, may be <code>null</code>
     */
    public MCRDatacenterRateLimitException(String message, Duration retryAfter) {
        super(message);
        this.retryAfter = retryAfter;
    }

    /**
     * Returns the time the datacenter asked to wait before the next request, e.g. from a <code>Retry-After</code>
     * header.
     *
     * @return the optional time to wait
     */
    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
