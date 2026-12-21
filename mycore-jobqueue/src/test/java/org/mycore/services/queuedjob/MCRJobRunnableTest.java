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

import java.util.List;
import java.util.Map;

import org.junit.Assert;
import org.junit.Test;
import org.mycore.common.MCRJPATestCase;
import org.mycore.common.processing.impl.MCRCentralProcessableRegistry;
import org.mycore.services.queuedjob.action.MCRTestJobAction1;
import org.mycore.services.queuedjob.config2.MCRConfiguration2JobConfig;

import jakarta.persistence.EntityTransaction;

public class MCRJobRunnableTest extends MCRJPATestCase {

    @Test
    public void testRetryLaterDoesNotCountAsTry() throws InterruptedException {
        MCRJob job = runJob("retryLater");

        Assert.assertEquals(MCRJobStatus.ERROR, job.getStatus());
        Assert.assertEquals(Integer.valueOf(0), job.getTries());
    }

    @Test
    public void testErrorCountsAsTry() throws InterruptedException {
        MCRJob job = runJob("error");

        Assert.assertEquals(MCRJobStatus.ERROR, job.getStatus());
        Assert.assertEquals(Integer.valueOf(1), job.getTries());
    }

    private MCRJob runJob(String failureParameter) throws InterruptedException {
        MCRJobConfig config = new MCRConfiguration2JobConfig();
        MCRJobDAOJPAImpl dao = new MCRJobDAOJPAImpl();

        MCRJob job = new MCRJob(MCRTestJobAction1.class);
        job.setParameter(failureParameter, "true");
        job.setStatus(MCRJobStatus.PROCESSING);
        job.setTries(0);
        dao.addJob(job);

        EntityTransaction transaction = getEntityManager().get().getTransaction();
        transaction.commit();

        MCRJobRunnable runnable = new MCRJobRunnable(job, config, List.of(), new MCRTestJobAction1(job));
        Thread thread = new Thread(runnable);
        thread.start();
        thread.join(60_000);

        transaction.begin();
        getEntityManager().get().clear();
        return dao.getJobs(MCRTestJobAction1.class, null, null, null, null).getFirst();
    }

    @Override
    protected Map<String, String> getTestProperties() {
        Map<String, String> props = super.getTestProperties();
        props.put("MCR.Processable.Registry.Class", MCRCentralProcessableRegistry.class.getName());
        return props;
    }
}
