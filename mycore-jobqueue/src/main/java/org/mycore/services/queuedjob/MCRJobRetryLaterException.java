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
import java.util.concurrent.ExecutionException;

/**
 * Thrown by {@link MCRJobAction#execute()} if a job could not be executed because of a temporary condition, e.g. a
 * rate limit of a remote service. The job is set to {@link MCRJobStatus#ERROR} without counting as a failed try, so
 * it is retried after {@link MCRJobConfig#timeTillReset(Class)} by the {@link MCRJobResetter}.
 */
public class MCRJobRetryLaterException extends ExecutionException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Creates a new instance.
     *
     * @param message the detail message
     * @param cause the cause, may be <code>null</code>
     */
    public MCRJobRetryLaterException(String message, Throwable cause) {
        super(message, cause);
    }
}
