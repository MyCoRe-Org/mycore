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


package org.mycore.services.queuedjob;

import java.io.Serial;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutionException;

/**
 * Thrown by {@link MCRJobAction#execute()} if a job could not be executed because of a temporary condition, e.g. a
 * rate limit of a remote service. The job is set to {@link MCRJobStatus#ERROR} without counting as a failed try, so
 * it is retried after {@link MCRJobConfig#timeTillReset(Class)} by the {@link MCRJobResetter}. No further job of the
 * same action is started for {@link MCRJobConfig#rateLimitPause(Class)} or {@link #getRetryAfter()}, whichever is
 * longer, but not longer than {@link MCRJobConfig#rateLimitMaxPause(Class)}.
 */
public class MCRJobRetryLaterException extends ExecutionException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final Duration retryAfter;

    /**
     * Creates a new instance.
     *
     * @param message the detail message
     * @param cause the cause, may be <code>null</code>
     */
    public MCRJobRetryLaterException(String message, Throwable cause) {
        this(message, cause, null);
    }

    /**
     * Creates a new instance.
     *
     * @param message the detail message
     * @param cause the cause, may be <code>null</code>
     * @param retryAfter the time the remote service asked to wait before the next request, may be <code>null</code>
     */
    public MCRJobRetryLaterException(String message, Throwable cause, Duration retryAfter) {
        super(message, cause);
        this.retryAfter = retryAfter;
    }

    /**
     * Returns the time the remote service asked to wait before the next request.
     *
     * @return the optional time to wait
     */
    public Optional<Duration> getRetryAfter() {
        return Optional.ofNullable(retryAfter);
    }
}
