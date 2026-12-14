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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.common.processing.impl.MCRCentralProcessableRegistry;
import org.mycore.services.queuedjob.action.MCRTestJobAction2;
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
    @MCRTestProperty(key = "MCR.QueuedJob.MCRTestJobAction2.RateLimit.Period", string = "2")
})
public class MCRJobThreadStarterRateLimitTest {

    private static final int JOB_COUNT = 3;

    private static final long MIN_JOB_INTERVAL_MS = 1000;

    @Test
    public void testJobStartsAreSpread() throws InterruptedException {
        MCRConfiguration2JobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();
        MCRJobQueue queue = new MCRJobQueue(MCRTestJobAction2.class, config, dao);
        MCRJobThreadStarter starter = new MCRJobThreadStarter(MCRTestJobAction2.class, config, queue);

        for (int i = 0; i < JOB_COUNT; i++) {
            MCRJob job = new MCRJob(MCRTestJobAction2.class);
            job.setParameter("count", String.valueOf(i));
            job.setStatus(MCRJobStatus.NEW);
            job.setAdded(new Date());
            queue.offer(job);
        }
        MCRJPATestHelper.startNewTransaction();

        Thread thread = new Thread(starter);
        thread.start();
        try {
            long deadline = System.currentTimeMillis() + 10_000;
            while (getFinishedJobs(dao).size() < JOB_COUNT && System.currentTimeMillis() < deadline) {
                Thread.sleep(100);
                MCRJPATestHelper.startNewTransaction();
            }
        } finally {
            starter.prepareClose();
            starter.close();
        }

        List<Long> starts = getFinishedJobs(dao).stream()
            .map(job -> job.getStart().getTime())
            .sorted()
            .toList();
        assertEquals(JOB_COUNT, starts.size(), "All jobs should be finished");
        for (int i = 1; i < starts.size(); i++) {
            long interval = starts.get(i) - starts.get(i - 1);
            assertTrue(interval >= MIN_JOB_INTERVAL_MS - 100,
                "Jobs should be started at least " + MIN_JOB_INTERVAL_MS + " ms apart, but was " + interval + " ms");
        }
    }

    private static List<MCRJob> getFinishedJobs(MCRJobDAOJPAImpl dao) {
        return dao.getJobs(MCRTestJobAction2.class, null, null, null, null).stream()
            .filter(job -> job.getStatus() == MCRJobStatus.FINISHED)
            .toList();
    }
}
