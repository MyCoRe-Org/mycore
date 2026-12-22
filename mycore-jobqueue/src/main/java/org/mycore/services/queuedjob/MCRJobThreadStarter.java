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

import java.lang.reflect.Constructor;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.mycore.backend.jpa.MCREntityManagerProvider;
import org.mycore.common.MCRSession;
import org.mycore.common.MCRSessionMgr;
import org.mycore.common.MCRSystemUserInformation;
import org.mycore.common.events.MCRShutdownHandler;
import org.mycore.common.events.MCRShutdownHandler.Closeable;
import org.mycore.common.processing.MCRProcessableCollection;
import org.mycore.common.processing.MCRProcessableDefaultCollection;
import org.mycore.common.processing.MCRProcessableManager;
import org.mycore.util.concurrent.processing.MCRProcessableExecutor;
import org.mycore.util.concurrent.processing.MCRProcessableFactory;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityTransaction;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.RollbackException;

/**
 * Pulls {@link MCRJob}s from Database and starts {@link MCRJobRunnable}s.
 *
 * @author René Adler
 * @author Sebastian Hofmann
 */
public class MCRJobThreadStarter implements Runnable, Closeable {

    private static final long ONE_MINUTE_IN_MS = TimeUnit.MINUTES.toMillis(1);

    private static final long ONE_MINUTE_IN_NANOS = TimeUnit.MINUTES.toNanos(1);

    private static final Logger LOGGER = LogManager.getLogger();

    private static final String PROPERTY_PAUSED_UNTIL = "pausedUntil";

    private final MCRJobQueue jobQueue;

    private final ThreadPoolExecutor jobExecutor;

    private final Class<? extends MCRJobAction> action;

    private volatile boolean running = true;

    private final MCRProcessableDefaultCollection processableCollection;

    private final BlockingQueue<Runnable> workQueue = new LinkedBlockingQueue<>();

    private final ReentrantLock runLock;

    private final ListenerNotifier listener;

    private MCRProcessableExecutor processableExecutor;

    private final AtomicInteger activeThreads = new AtomicInteger();

    private final int maxJobThreadCount;

    private final MCRJobConfig config;

    private final Duration minJobInterval;

    private final Duration rateLimitPause;

    private final Duration rateLimitMaxPause;

    private final AtomicLong nextJobStart = new AtomicLong(System.nanoTime());

    private volatile Instant pausedUntil = Instant.MIN;

    MCRJobThreadStarter(Class<? extends MCRJobAction> action, MCRJobConfig config, MCRJobQueue jobQueue) {
        this.config = config;
        MCRShutdownHandler.getInstance().addCloseable(this);
        this.action = action;
        runLock = new ReentrantLock();

        this.jobQueue = jobQueue;

        // listen for new jobs
        listener = new ListenerNotifier(this::pause);
        jobQueue.addListener(listener);

        maxJobThreadCount = config.maxJobThreadCount(action).orElseGet(config::maxJobThreadCount);
        Integer maxTryCount = config.maxTryCount(action).orElseGet(config::maxTryCount);
        Boolean activated = config.activated(action).orElseGet(config::activated);
        Duration timeTillReset = config.timeTillReset(action).orElseGet(config::timeTillReset);
        minJobInterval = config.rateLimitMaxJobs(action).or(config::rateLimitMaxJobs)
            .filter(maxJobs -> maxJobs > 0)
            .map(maxJobs -> config.rateLimitPeriod(action).orElseGet(config::rateLimitPeriod).dividedBy(maxJobs))
            .orElse(Duration.ZERO);
        rateLimitPause = config.rateLimitPause(action).orElseGet(config::rateLimitPause);
        rateLimitMaxPause = config.rateLimitMaxPause(action).orElseGet(config::rateLimitMaxPause);

        jobExecutor = new ActiveCountingThreadPoolExecutor(maxJobThreadCount, workQueue,
            new JobThreadFactory(getSimpleActionName()), activeThreads, listener);

        processableCollection = new MCRProcessableDefaultCollection(getName());
        processableCollection.setProperty("activated", activated);
        processableCollection.setProperty("maxTryCount", maxTryCount);
        processableCollection.setProperty("maxJobThreadCount", maxJobThreadCount);
        processableCollection.setProperty("timeTillReset", timeTillReset.toString());
        processableCollection.setProperty("minJobInterval", minJobInterval.toString());
        processableCollection.setProperty("rateLimitPause", rateLimitPause.toString());
        processableCollection.setProperty("rateLimitMaxPause", rateLimitMaxPause.toString());
        MCRProcessableManager.getInstance().getRegistry().register(processableCollection);
    }

    /**
     * Starts local threads ({@link MCRJobRunnable}) and gives {@link MCRJob} instances to them.
     * Use property <code>"MCR.QueuedJob.JobThreads"</code> to specify how many concurrent threads should be running.
     * <code>"MCR.QueuedJob.activated"</code> can be used activate or deactivate general {@link MCRJob} running.
     */
    @Override
    public void run() {
        boolean activated = config.activated(action).orElseGet(config::activated);
        LOGGER.info("JobQueue {} is {}", action::getName, () -> activated ? "activated" : "deactivated");

        if (!activated) {
            return;
        }

        Thread.currentThread().setName(getName());
        //get this MCRSession a speaking name
        MCRSessionMgr.unlock();
        MCRSession mcrSession = MCRSessionMgr.getCurrentSession();
        mcrSession.setUserInformation(MCRSystemUserInformation.SYSTEM_USER);

        running = true;
        processableExecutor = MCRProcessableFactory.newPool(jobExecutor, processableCollection);
        processableCollection.setProperty("running", running);

        LOGGER.info("JobManager for {} with {} thread(s) is started", action::getName, this::getMaxJobThreadCount);
        while (running) {
            try {
                while (awaitRateLimit() && hasFreeJobThreads()) {
                    if (!scheduleNextJob()) {
                        break;
                    }
                    nextJobStart.accumulateAndGet(System.nanoTime() + minJobInterval.toNanos(),
                        MCRJobThreadStarter::later);
                }
                if (running) {
                    listener.awaitSignal(ONE_MINUTE_IN_NANOS);
                }
            } catch (PersistenceException e) {
                LOGGER.warn("We have an database error, sleep and run later.", e);
                try {
                    Thread.sleep(ONE_MINUTE_IN_MS);
                } catch (InterruptedException ie) {
                    LOGGER.error("Waiting for database was interrupted.", ie);
                }
            } catch (Exception e) {
                LOGGER.error("Keep running while catching exceptions.", e);
            }
        }
        processableCollection.setProperty("running", running);

        LOGGER.info("{} thread finished", this::getName);
        MCRSessionMgr.releaseCurrentSession();
    }

    /**
     * Waits until the next job may be started according to the configured rate limit.
     * @return true if the job manager is still running
     */
    private boolean awaitRateLimit() throws InterruptedException {
        long remaining = nextJobStart.get() - System.nanoTime();
        while (running && remaining > 0) {
            Instant pauseEnd = pausedUntil;
            if (pauseEnd.isAfter(Instant.now())) {
                processableCollection.setProperty(PROPERTY_PAUSED_UNTIL, pauseEnd.toString());
            }
            listener.awaitSignal(remaining);
            remaining = nextJobStart.get() - System.nanoTime();
        }
        processableCollection.setProperty(PROPERTY_PAUSED_UNTIL, null);
        return running;
    }

    /**
     * Delays the next job start after a job failed with {@link MCRJobRetryLaterException}, for the configured pause
     * or the time the remote service asked to wait, whichever is longer. The time the remote service asked to wait is
     * limited to the configured maximum pause.
     * @param exception the exception the job failed with
     */
    private synchronized void pause(MCRJobRetryLaterException exception) {
        if (!rateLimitPause.isPositive()) {
            return;
        }
        Duration pause = exception.getRetryAfter()
            .map(retryAfter -> retryAfter.compareTo(rateLimitMaxPause) > 0 ? rateLimitMaxPause : retryAfter)
            .filter(retryAfter -> retryAfter.compareTo(rateLimitPause) > 0)
            .orElse(rateLimitPause);
        long pauseEnd = System.nanoTime() + pause.toNanos();
        if (nextJobStart.accumulateAndGet(pauseEnd, MCRJobThreadStarter::later) == pauseEnd) {
            Instant pauseEndTime = Instant.now().plus(pause);
            pausedUntil = pauseEndTime;
            LOGGER.warn("No job of {} is started until {}: {}", action::getName, () -> pauseEndTime,
                exception::getMessage);
        }
    }

    private static long later(long nanoTime, long otherNanoTime) {
        return otherNanoTime - nanoTime > 0 ? otherNanoTime : nanoTime;
    }

    /**
     * @return true if a job was scheduled and there could be more jobs
     */
    private boolean scheduleNextJob() {
        runLock.lock();
        try {
            if (!running) {
                return false;
            }
            MCRJob job = null;
            MCRJobAction action = null;
            try (EntityManager em = MCREntityManagerProvider.getCurrentEntityManager()) {
                EntityTransaction transaction = em.getTransaction();
                try {
                    transaction.begin();
                    job = jobQueue.poll();
                    processableCollection.setProperty("queue size", jobQueue.size());
                    if (job != null) {
                        action = toMCRJobAction(job);
                        if (action != null && !action.isActivated()) {
                            job.setStatus(MCRJobStatus.NEW);
                            job.setStart(null);
                        }
                    }
                    transaction.commit();
                } catch (RollbackException e) {
                    LOGGER.error("Error while getting next job.", e);
                    try {
                        transaction.rollback();
                    } catch (RuntimeException re) {
                        LOGGER.warn("Could not rollback transaction.", re);
                    }
                }
            }
            if (job != null && action != null && action.isActivated() && !jobExecutor.isShutdown()) {
                LOGGER.info("Creating:{}", job);
                activeThreads.incrementAndGet();
                try {
                    processableExecutor.submit(new MCRJobRunnable(job, config, List.of(listener), action));
                } catch (RuntimeException e) {
                    activeThreads.decrementAndGet();
                    throw e;
                }
                return true;
            }
        } finally {
            runLock.unlock();
        }
        return false;
    }

    private boolean hasFreeJobThreads() {
        return activeThreads.get() < getMaxJobThreadCount();
    }

    private int getMaxJobThreadCount() {
        return maxJobThreadCount;
    }

    /**
     * stops transmitting {@link MCRJob} to {@link MCRJobRunnable} and prepares shutdown.
     */
    @Override
    public void prepareClose() {
        LOGGER.info("Closing manager thread");
        //signal manager thread to stop now
        running = false;
        //Wake up, Neo!
        LOGGER.debug("Wake up queue");
        listener.signal();
        runLock.lock();
        try {
            if (processableExecutor != null) {
                LOGGER.debug("Shutdown executor jobs.");
                processableExecutor.executor().shutdown();
                try {
                    LOGGER.debug("Await termination of executor jobs.");
                    processableExecutor.executor().awaitTermination(60, TimeUnit.SECONDS);
                    LOGGER.debug("All jobs finished.");
                } catch (InterruptedException e) {
                    LOGGER.debug("Could not wait 60 seconds...", e);
                }
            }
        } finally {
            runLock.unlock();
        }
    }

    /**
     * Shuts down this thread and every local threads spawned by {@link #run()}.
     */
    @Override
    public void close() {
        if (processableExecutor != null && !processableExecutor.executor().isShutdown()) {
            LOGGER.info("We are in a hurry, closing service right now");
            this.jobExecutor.shutdownNow();
            try {
                this.jobExecutor.awaitTermination(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                LOGGER.debug("Could not wait  60 seconds...", e);
            }
        }
    }

    @Override
    public int getPriority() {
        return MCRShutdownHandler.Closeable.DEFAULT_PRIORITY - 1;
    }

    private String getSimpleActionName() {
        return action.getSimpleName();
    }

    /**
     * Returns the name of this job manager.
     *
     * @return the name
     */
    public String getName() {
        return getSimpleActionName() + " Manager";
    }

    /**
     * Returns the processable collection assigned to this job manager.
     *
     * @return the processable collection
     */
    public MCRProcessableCollection getProcessableCollection() {
        return processableCollection;
    }

    private static MCRJobAction toMCRJobAction(MCRJob job) {
        try {
            Constructor<? extends MCRJobAction> actionConstructor = job.getAction().getConstructor(MCRJob.class);
            return actionConstructor.newInstance(job);
        } catch (Exception e) {
            LOGGER.error(e::getMessage, e);
        }

        return null;
    }

    /**
     * Notifies waiting threads when a job is set to error, success or processing. When a job is added to the queue, the
     * Thread is notified after the session is committed.
     */
    private static final class ListenerNotifier implements MCRJobQueueEventListener, MCRJobStatusListener {

        private final Consumer<MCRJobRetryLaterException> retryLaterHandler;

        private boolean signalled;

        ListenerNotifier(Consumer<MCRJobRetryLaterException> retryLaterHandler) {
            this.retryLaterHandler = retryLaterHandler;
        }

        /**
         * Wakes up the job manager. A signal that arrives while the manager is scheduling instead of waiting is
         * remembered, so it is not lost.
         */
        synchronized void signal() {
            signalled = true;
            notifyAll();
        }

        synchronized void awaitSignal(long timeoutNanos) throws InterruptedException {
            long deadline = System.nanoTime() + timeoutNanos;
            long remaining = timeoutNanos;
            while (!signalled && remaining > 0) {
                TimeUnit.NANOSECONDS.timedWait(this, remaining);
                remaining = deadline - System.nanoTime();
            }
            signalled = false;
        }

        @Override
        public void onJobAdded(MCRJob job) {
            // a job was added to the queue, but the transaction is not yet committed, so we have to wait for it.
            MCRSessionMgr.getCurrentSession().onCommit(this::signal);
        }

        @Override
        public void onError(MCRJob job, Exception e) {
            if (e instanceof MCRJobRetryLaterException retryLaterException) {
                retryLaterHandler.accept(retryLaterException);
            }
            signal();
        }

        @Override
        public void onSuccess(MCRJob job) {
            signal();
        }

        @Override
        public void onProcessing(MCRJob job) {
            signal();
        }
    }

    /**
     * A {@link ThreadFactory} that creates threads with a given name prefix.
     */
    private static final class JobThreadFactory implements ThreadFactory {

        private final String actionName;

        private AtomicInteger tNum = new AtomicInteger(0);

        JobThreadFactory(String simpleActionName) {
            this.actionName = simpleActionName;
        }

        @Override
        public Thread newThread(Runnable r) {
            return new Thread(r, actionName + "Worker#" + tNum.incrementAndGet());
        }
    }

    /**
     * A {@link ThreadPoolExecutor} that decrements the number of active threads when a job is done. The number is
     * incremented before a job is submitted, so the manager never submits more jobs than there are threads.
     */
    private static final class ActiveCountingThreadPoolExecutor extends ThreadPoolExecutor {

        private final AtomicInteger activeThreads;

        private final ListenerNotifier jobThreadFreed;

        ActiveCountingThreadPoolExecutor(int maxJobThreadCount,
            BlockingQueue<Runnable> workQueue,
            JobThreadFactory jobThreadFactory,
            AtomicInteger activeThreads,
            ListenerNotifier jobThreadFreed) {
            super(maxJobThreadCount, maxJobThreadCount, 1, TimeUnit.DAYS, workQueue, jobThreadFactory);
            this.activeThreads = activeThreads;
            this.jobThreadFreed = jobThreadFreed;
        }

        @Override
        protected void afterExecute(Runnable r, Throwable t) {
            super.afterExecute(r, t);
            activeThreads.decrementAndGet();
            // the listeners were notified while this job still occupied its thread, so notify again now that the
            // thread is actually free, otherwise the manager only notices it after ONE_MINUTE_IN_NANOS
            jobThreadFreed.signal();
        }

    }

}
