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

package org.mycore.common.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mycore.test.MyCoReTest;

@MyCoReTest
public class MCRAbstractProcessableTest {

    private static final int ITERATIONS = 1_000;

    /**
     * A thread that observes a status other than {@link MCRProcessableStatus#CREATED} must also see the
     * matching start time (and end time for final states). Otherwise, listeners like the processing websocket
     * fail with a NullPointerException when a task is picked up by a worker while it is being registered.
     */
    @Test
    public void timesAreVisibleWithStatus() throws Exception {
        ExecutorService readerPool = Executors.newSingleThreadExecutor();
        try {
            int missingStartTimes = 0;
            int missingEndTimes = 0;
            for (int i = 0; i < ITERATIONS; i++) {
                TestProcessable processable = new TestProcessable();
                CountDownLatch readerReady = new CountDownLatch(1);
                Future<int[]> reader = readerPool.submit(() -> {
                    readerReady.countDown();
                    int[] missing = new int[2];
                    while (processable.isCreated()) {
                        Thread.onSpinWait();
                    }
                    if (processable.getStartTime() == null) {
                        missing[0]++;
                    }
                    while (!processable.isDone()) {
                        Thread.onSpinWait();
                    }
                    if (processable.getEndTime() == null) {
                        missing[1]++;
                    }
                    return missing;
                });
                readerReady.await();
                processable.setStatus(MCRProcessableStatus.PROCESSING);
                processable.setStatus(MCRProcessableStatus.SUCCESSFUL);
                int[] missing = reader.get(10, TimeUnit.SECONDS);
                missingStartTimes += missing[0];
                missingEndTimes += missing[1];
            }
            assertEquals(0, missingStartTimes, "status was PROCESSING but start time was not set yet");
            assertEquals(0, missingEndTimes, "status was SUCCESSFUL but end time was not set yet");
        } finally {
            readerPool.shutdownNow();
        }
    }

    private static final class TestProcessable extends MCRAbstractProcessable {
    }

}
