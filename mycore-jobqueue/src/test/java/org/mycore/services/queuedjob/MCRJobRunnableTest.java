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

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mycore.backend.jpa.MCREntityManagerProvider;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.common.processing.impl.MCRCentralProcessableRegistry;
import org.mycore.services.queuedjob.action.MCRTestJobAction1;
import org.mycore.services.queuedjob.config2.MCRConfiguration2JobConfig;
import org.mycore.test.MCRJPAExtension;
import org.mycore.test.MCRJPATestHelper;
import org.mycore.test.MyCoReTest;

@MyCoReTest
@ExtendWith(MCRJPAExtension.class)
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.Processable.Registry.Class", classNameOf = MCRCentralProcessableRegistry.class)
})
public class MCRJobRunnableTest {

    @Test
    public void testRetryLaterDoesNotCountAsTry() throws InterruptedException {
        MCRJob job = runJob("retryLater");

        assertEquals(MCRJobStatus.ERROR, job.getStatus());
        assertEquals(Integer.valueOf(0), job.getTries());
    }

    @Test
    public void testErrorCountsAsTry() throws InterruptedException {
        MCRJob job = runJob("error");

        assertEquals(MCRJobStatus.ERROR, job.getStatus());
        assertEquals(Integer.valueOf(1), job.getTries());
    }

    private MCRJob runJob(String failureParameter) throws InterruptedException {
        MCRJobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();

        MCRJob job = new MCRJob(MCRTestJobAction1.class);
        job.setParameter(failureParameter, "true");
        job.setStatus(MCRJobStatus.PROCESSING);
        job.setTries(0);
        dao.addJob(job);

        MCRJPATestHelper.endTransaction();

        MCRJobRunnable runnable = new MCRJobRunnable(job, config, List.of(), new MCRTestJobAction1(job));
        Thread thread = new Thread(runnable);
        thread.start();
        thread.join(60_000);

        MCRJPATestHelper.beginTransaction();
        MCREntityManagerProvider.getCurrentEntityManager().clear();
        return dao.getJobs(MCRTestJobAction1.class, null, null, null, null).getFirst();
    }
}
