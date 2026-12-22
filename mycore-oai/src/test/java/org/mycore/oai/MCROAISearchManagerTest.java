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

package org.mycore.oai;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.Test;
import org.mycore.common.MCRSession;
import org.mycore.common.MCRSessionMgr;
import org.mycore.common.MCRTestCase;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.oai.pmh.Header;
import org.mycore.oai.pmh.MetadataFormat;
import org.mycore.oai.pmh.Record;
import org.mycore.oai.set.MCRSet;

@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.OAIDataProvider.RunListRecordsParallel", string = "true"),
    @MCRTestProperty(key = "MCR.OAIDataProvider.ListRecordsThreads", string = "2")
})
public class MCROAISearchManagerTest extends MCRTestCase {

    private static final int RECORD_COUNT = 10;

    @Test
    public void getRecordListReturnsAllRecordsIfInterrupted() throws Exception {
        MCROAISearchManager searchManager = new MCROAISearchManager();
        searchManager.objManager = new SlowObjectManager();
        List<Header> headers = IntStream.range(0, RECORD_COUNT)
            .mapToObj(i -> new Header("oai:test:" + i, Instant.EPOCH))
            .toList();

        ExecutorService requestExecutor = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).factory());
        try {
            Result result = requestExecutor.submit(() -> getRecordListInterrupted(searchManager, headers))
                .get(10, TimeUnit.SECONDS);
            assertEquals(headers.stream().map(Header::getId).toList(), result.recordIds());
            assertTrue("interrupt status should be preserved", result.interrupted());
        } finally {
            requestExecutor.shutdownNow();
        }
    }

    private static Result getRecordListInterrupted(MCROAISearchManager searchManager, List<Header> headers) {
        MCRSessionMgr.unlock();
        MCRSession session = MCRSessionMgr.getCurrentSession();
        try {
            Thread.currentThread().interrupt();
            List<Record> records = searchManager.getRecordList(new TestSearcher(), new TestResult(headers));
            return new Result(records.stream().map(record -> record.getHeader().getId()).toList(),
                Thread.interrupted());
        } finally {
            MCRSessionMgr.releaseCurrentSession();
            session.close();
        }
    }

    private record Result(List<String> recordIds, boolean interrupted) {
    }

    private static final class SlowObjectManager extends MCROAIObjectManager {

        @Override
        public Record getRecord(Header header, MetadataFormat format) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Record(header);
        }
    }

    private static final class TestSearcher extends MCROAISearcher {

        @Override
        public Optional<Header> getHeader(String mcrId) {
            return Optional.empty();
        }

        @Override
        public MCROAIResult query(String cursor) {
            throw new UnsupportedOperationException();
        }

        @Override
        public MCROAIResult query(MCRSet set, Instant from, Instant until) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Instant> getEarliestTimestamp() {
            return Optional.empty();
        }
    }

    private record TestResult(List<Header> list) implements MCROAIResult {

        @Override
        public int getNumHits() {
            return list.size();
        }

        @Override
        public Optional<String> nextCursor() {
            return Optional.empty();
        }
    }
}
