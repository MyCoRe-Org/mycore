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

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * Holds the configuration for the {@link MCRJobQueue} and related classes.
 * @author Sebastian Hofmann
 */
public interface MCRJobConfig {

    /**
     * The time in seconds after which a job with the given action is reset to {@link MCRJobStatus#NEW} if it is in
     * status {@link MCRJobStatus#ERROR} for this time.
     * @param action the action
     * @return the time as duration
     */
    Optional<Duration> timeTillReset(Class<? extends MCRJobAction> action);

    /**
     * The count of tries that are allowed for the given action. After this count is reached, the job will be marked as 
     * {@link MCRJobStatus#MAX_TRIES} and will not be executed again.
     * @param action the action
     * @return the optional count
     */
    Optional<Integer> maxTryCount(Class<? extends MCRJobAction> action);

    /**
     * The count of job threads that can be executed in parallel for the given action.
     * @param action the action
     * @return the optional count
     */
    Optional<Integer> maxJobThreadCount(Class<? extends MCRJobAction> action);

    /**
     * A boolean value indicating if the given action is activated. Activated = false means that the job queue will not
     * return jobs for this action or accept new jobs for this action.
     * @param action the action
     * @return the optional boolean value
     */
    Optional<Boolean> activated(Class<? extends MCRJobAction> action);

    /**
     * The count of job threads that can be executed in parallel for all actions.
     * @return the count
     */
    Integer maxJobThreadCount();

    /**
     * The time in seconds after which a job is reset to {@link MCRJobStatus#NEW} if it is in status
     * {@link MCRJobStatus#ERROR} for this time.
     * @return the time as duration
     */
    Duration timeTillReset();

    /**
     * The count of tries that are allowed for all actions. After this count is reached, the job will be marked as
     * {@link MCRJobStatus#MAX_TRIES} and will not be executed again.
     * @return the count
     */
    Integer maxTryCount();

    /**
     * A boolean value indicating if the job queue is activated. Activated = false means that the job queue will not
     * return jobs or accept new jobs.
     * @return the boolean value
     */
    Boolean activated();

    /**
     * The multiplier used for exponential backoff when retrying failed jobs. The actual delay before a retry is
     * calculated as {@code timeTillReset * multiplier^(tries-1)}. A multiplier of 1 (default) means no exponential
     * backoff, i.e. the delay is constant. A multiplier of 2 means the delay doubles with each retry.
     * @param action the action
     * @return the optional multiplier
     */
    Optional<Integer> retryDelayMultiplier(Class<? extends MCRJobAction> action);

    /**
     * The default multiplier used for exponential backoff when retrying failed jobs.
     * @return the multiplier
     * @see #retryDelayMultiplier(Class)
     */
    Integer retryDelayMultiplier();

    /**
     * The maximum count of jobs of the given action that are started within {@link #rateLimitPeriod(Class)}. The job
     * starts are spread evenly over the period. If empty, the start of jobs is not limited.
     * @param action the action
     * @return the optional count
     */
    Optional<Integer> rateLimitMaxJobs(Class<? extends MCRJobAction> action);

    /**
     * The maximum count of jobs of every action that are started within {@link #rateLimitPeriod()}.
     * @return the optional count
     * @see #rateLimitMaxJobs(Class)
     */
    Optional<Integer> rateLimitMaxJobs();

    /**
     * The period for {@link #rateLimitMaxJobs(Class)} of the given action.
     * @param action the action
     * @return the optional period as duration
     */
    Optional<Duration> rateLimitPeriod(Class<? extends MCRJobAction> action);

    /**
     * The period for {@link #rateLimitMaxJobs()} of all actions.
     * @return the period as duration
     */
    Duration rateLimitPeriod();

    /**
     * The time no job of the given action is started after a job failed with {@link MCRJobRetryLaterException}. The
     * pause applies to all jobs of the action, even if they call different services.
     * @param action the action
     * @return the optional pause as duration
     */
    Optional<Duration> rateLimitPause(Class<? extends MCRJobAction> action);

    /**
     * The time no job of an action is started after a job of that action failed with
     * {@link MCRJobRetryLaterException}. A pause of zero disables the pause.
     * @return the pause as duration
     * @see #rateLimitPause(Class)
     */
    Duration rateLimitPause();

    /**
     * The upper limit for the time a remote service may ask to wait ({@link MCRJobRetryLaterException#getRetryAfter()})
     * before the next job of the given action is started.
     * @param action the action
     * @return the optional maximum pause as duration
     */
    Optional<Duration> rateLimitMaxPause(Class<? extends MCRJobAction> action);

    /**
     * The upper limit for the time a remote service may ask to wait before the next job of an action is started.
     * @return the maximum pause as duration
     * @see #rateLimitMaxPause(Class)
     */
    Duration rateLimitMaxPause();

    /**
     * Returns the list of {@link MCRJobStatusListener} for the given action.
     * @param action the action
     * @return the list of listeners
     */
    List<MCRJobStatusListener> jobStatusListeners(Class<? extends MCRJobAction> action);
}
