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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.common.processing.MCRProcessable;
import org.mycore.common.processing.MCRProcessableCollection;
import org.mycore.common.processing.MCRProcessableCollectionListener;
import org.mycore.common.processing.impl.MCRCentralProcessableRegistry;
import org.mycore.services.queuedjob.action.MCRTestJobAction2;
import org.mycore.services.queuedjob.action.MCRTestJobActionBase;
import org.mycore.services.queuedjob.config2.MCRConfiguration2JobConfig;
import org.mycore.test.MCRJPAExtension;
import org.mycore.test.MCRJPATestHelper;
import org.mycore.test.MyCoReTest;

@MyCoReTest
@ExtendWith(MCRJPAExtension.class)
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.Processable.Registry.Class", classNameOf = MCRCentralProcessableRegistry.class),
    @MCRTestProperty(key = "MCR.QueuedJob.MCRTestJobAction2.JobThreads", string = "2"),
    @MCRTestProperty(key = "MCR.QueuedJob.MCRTestJobAction2.RateLimit.MaxJobs", string = "2"),
    @MCRTestProperty(key = "MCR.QueuedJob.MCRTestJobAction2.RateLimit.Period", string = "2"),
    @MCRTestProperty(key = "MCR.QueuedJob.SlowJobAction.JobThreads", string = "2"),
    @MCRTestProperty(key = "MCR.QueuedJob.SlowJobAction.RateLimit.MaxJobs", string = "10"),
    @MCRTestProperty(key = "MCR.QueuedJob.SlowJobAction.RateLimit.Period", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongIntervalJobAction.JobThreads", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongIntervalJobAction.RateLimit.MaxJobs", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongIntervalJobAction.RateLimit.Period", string = "60"),
    @MCRTestProperty(key = "MCR.QueuedJob.PausingJobAction.JobThreads", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.PausingJobAction.RateLimit.Pause", string = "2"),
    @MCRTestProperty(key = "MCR.QueuedJob.RetryAfterJobAction.JobThreads", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.RetryAfterJobAction.RateLimit.Pause", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongRetryAfterJobAction.JobThreads", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongRetryAfterJobAction.RateLimit.Pause", string = "1"),
    @MCRTestProperty(key = "MCR.QueuedJob.LongRetryAfterJobAction.RateLimit.MaxPause", string = "2")
})
public class MCRJobThreadStarterRateLimitTest {

    private static final int JOB_COUNT = 3;

    private static final long MIN_JOB_INTERVAL_MS = 1000;

    private static final int SLOW_JOB_COUNT = 30;

    private static final long SLOW_JOB_MIN_DURATION_MS = 200;

    private static final long SLOW_JOB_INTERVAL_MS = 100;

    @Test
    public void testJobStartsAreSpread() throws InterruptedException {
        assertJobStartsAreSpread(MCRTestJobAction2.class, JOB_COUNT, MIN_JOB_INTERVAL_MS, 100);
    }

    @Test
    public void testJobStartsAreSpreadWhileJobThreadsAreBusy() throws InterruptedException {
        assertJobStartsAreSpread(SlowJobAction.class, SLOW_JOB_COUNT, SLOW_JOB_INTERVAL_MS, 50);
    }

    @Test
    public void testCloseDuringRateLimitWait() throws InterruptedException {
        MCRConfiguration2JobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();
        MCRJobQueue queue = new MCRJobQueue(LongIntervalJobAction.class, config, dao);
        MCRJobThreadStarter starter = new MCRJobThreadStarter(LongIntervalJobAction.class, config, queue);
        offerJobs(LongIntervalJobAction.class, queue, 2);

        Thread thread = new Thread(starter);
        thread.start();
        try {
            waitForFinishedJobs(LongIntervalJobAction.class, dao, 1);
        } finally {
            starter.prepareClose();
            starter.close();
        }

        thread.join(5000);
        assertFalse(thread.isAlive(), "The job manager should stop when closed during the rate limit wait");
    }

    @Test
    public void testPauseAfterRetryLater() throws InterruptedException {
        assertPauseAfterRetryLater(PausingJobAction.class, 2000);
    }

    @Test
    public void testLongerRetryAfterExtendsPause() throws InterruptedException {
        assertPauseAfterRetryLater(RetryAfterJobAction.class, 3000);
    }

    @Test
    public void testRetryAfterIsLimitedToMaxPause() throws InterruptedException {
        long interval = assertPauseAfterRetryLater(LongRetryAfterJobAction.class, 2000);
        assertTrue(interval < 10_000, "The pause should be limited to 2 s, but was " + interval + " ms");
    }

    private static long assertPauseAfterRetryLater(Class<? extends MCRJobAction> action, long pauseMs)
        throws InterruptedException {
        MCRConfiguration2JobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();
        MCRJobQueue queue = new MCRJobQueue(action, config, dao);
        MCRJobThreadStarter starter = new MCRJobThreadStarter(action, config, queue);
        PausedUntilListener pausedUntilListener = new PausedUntilListener();
        starter.getProcessableCollection().addListener(pausedUntilListener);
        offerJobs(action, queue, 2);

        Thread thread = new Thread(starter);
        thread.start();
        try {
            waitForFinishedJobs(action, dao, 1);
        } finally {
            starter.prepareClose();
            starter.close();
        }

        List<MCRJob> jobs = dao.getJobs(action, null, null, null, null);
        MCRJob failedJob = jobs.stream().filter(job -> job.getStatus() == MCRJobStatus.ERROR).findFirst()
            .orElseThrow();
        MCRJob finishedJob = jobs.stream().filter(job -> job.getStatus() == MCRJobStatus.FINISHED).findFirst()
            .orElseThrow();
        long interval = finishedJob.getStart().getTime() - failedJob.getStart().getTime();
        assertTrue(interval >= pauseMs,
            "The next job should be started at least " + pauseMs + " ms later, but was " + interval + " ms");
        assertEquals(2, pausedUntilListener.values.size(), "pausedUntil should be set and removed once");
        assertTrue(pausedUntilListener.values.get(0).isPresent(), "pausedUntil should be set during the pause");
        assertTrue(pausedUntilListener.values.get(1).isEmpty(), "pausedUntil should be removed after the pause");
        assertEquals(Set.of(thread), pausedUntilListener.threads, "Only the job manager should change pausedUntil");
        return interval;
    }

    private static void assertJobStartsAreSpread(Class<? extends MCRJobAction> action, int jobCount,
        long minJobIntervalMs, long toleranceMs) throws InterruptedException {
        MCRConfiguration2JobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();
        MCRJobQueue queue = new MCRJobQueue(action, config, dao);
        MCRJobThreadStarter starter = new MCRJobThreadStarter(action, config, queue);
        offerJobs(action, queue, jobCount);

        Thread thread = new Thread(starter);
        thread.start();
        try {
            waitForFinishedJobs(action, dao, jobCount);
        } finally {
            starter.prepareClose();
            starter.close();
        }

        List<Long> starts = getFinishedJobs(action, dao).stream()
            .map(job -> job.getStart().getTime())
            .sorted()
            .toList();
        assertEquals(jobCount, starts.size(), "All jobs should be finished");
        for (int i = 1; i < starts.size(); i++) {
            long interval = starts.get(i) - starts.get(i - 1);
            assertTrue(interval >= minJobIntervalMs - toleranceMs,
                "Jobs should be started at least " + minJobIntervalMs + " ms apart, but was " + interval + " ms");
        }
    }

    private static void offerJobs(Class<? extends MCRJobAction> action, MCRJobQueue queue, int jobCount) {
        for (int i = 0; i < jobCount; i++) {
            MCRJob job = new MCRJob(action);
            job.setParameter("count", String.valueOf(i));
            job.setStatus(MCRJobStatus.NEW);
            job.setAdded(new Date());
            queue.offer(job);
        }
        MCRJPATestHelper.startNewTransaction();
    }

    private static void waitForFinishedJobs(Class<? extends MCRJobAction> action, MCRJobDAOJPAImpl dao,
        int jobCount) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 20_000;
        while (getFinishedJobs(action, dao).size() < jobCount && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
            MCRJPATestHelper.startNewTransaction();
        }
    }

    private static List<MCRJob> getFinishedJobs(Class<? extends MCRJobAction> action, MCRJobDAOJPAImpl dao) {
        return dao.getJobs(action, null, null, null, null).stream()
            .filter(job -> job.getStatus() == MCRJobStatus.FINISHED)
            .toList();
    }

    private static final class PausedUntilListener implements MCRProcessableCollectionListener {

        private final List<Optional<Object>> values = new CopyOnWriteArrayList<>();

        private final Set<Thread> threads = ConcurrentHashMap.newKeySet();

        @Override
        public void onAdd(MCRProcessableCollection source, MCRProcessable processable) {
        }

        @Override
        public void onRemove(MCRProcessableCollection source, MCRProcessable processable) {
        }

        @Override
        public void onPropertyChange(MCRProcessableCollection source, String name, Object oldValue, Object newValue) {
            if (name.equals("pausedUntil")) {
                values.add(Optional.ofNullable(newValue));
                threads.add(Thread.currentThread());
            }
        }
    }

    public static class SlowJobAction extends MCRTestJobActionBase {

        public SlowJobAction(MCRJob job) {
            super(job);
        }

        @Override
        public void execute() throws ExecutionException {
            super.execute();
            long duration = SLOW_JOB_MIN_DURATION_MS + Integer.parseInt(job.getParameter("count")) * 137 % 400;
            try {
                Thread.sleep(duration);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public static class PausingJobAction extends MCRTestJobActionBase {

        private static final AtomicBoolean FAILED = new AtomicBoolean();

        public PausingJobAction(MCRJob job) {
            super(job);
        }

        @Override
        public void execute() throws ExecutionException {
            super.execute();
            if (!FAILED.getAndSet(true)) {
                throw new MCRJobRetryLaterException("Rate limit exceeded", null);
            }
        }
    }

    public static class RetryAfterJobAction extends MCRTestJobActionBase {

        private static final AtomicBoolean FAILED = new AtomicBoolean();

        public RetryAfterJobAction(MCRJob job) {
            super(job);
        }

        @Override
        public void execute() throws ExecutionException {
            super.execute();
            if (!FAILED.getAndSet(true)) {
                throw new MCRJobRetryLaterException("Rate limit exceeded", null, Duration.ofSeconds(3));
            }
        }
    }

    public static class LongRetryAfterJobAction extends MCRTestJobActionBase {

        private static final AtomicBoolean FAILED = new AtomicBoolean();

        public LongRetryAfterJobAction(MCRJob job) {
            super(job);
        }

        @Override
        public void execute() throws ExecutionException {
            super.execute();
            if (!FAILED.getAndSet(true)) {
                throw new MCRJobRetryLaterException("Rate limit exceeded", null, Duration.ofHours(1));
            }
        }
    }

    public static class LongIntervalJobAction extends MCRTestJobActionBase {

        public LongIntervalJobAction(MCRJob job) {
            super(job);
        }
    }
}
