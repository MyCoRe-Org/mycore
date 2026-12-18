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

package org.mycore.solr.common.xml;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrRequest;
import org.apache.solr.common.util.NamedList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.solr.MCRSolrIndex;
import org.mycore.solr.MCRSolrIndexRegistry;
import org.mycore.solr.MCRSolrIndexRegistryManager;
import org.mycore.solr.MCRSolrIndexType;
import org.mycore.test.MyCoReTest;

@MyCoReTest
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.Solr.IndexRegistry.Class",
        classNameOf = MCRSolrQueryURIResolverTest.RecordingIndexRegistry.class)
})
public class MCRSolrQueryURIResolverTest {

    private static final List<RecordedRequest> REQUESTS = new ArrayList<>();

    @BeforeEach
    public void setUp() {
        REQUESTS.clear();
        MCRSolrIndexRegistryManager.reloadRegistry();
    }

    @Test
    public void resolveWithoutRequestHandlerUsesSelect() {
        new MCRSolrQueryURIResolver().resolve("solr:q=%2BobjectType%3Adocument", null);

        assertEquals(List.of(new RecordedRequest("main", "/select", "+objectType:document")), REQUESTS);
    }

    @Test
    public void resolveWithRequestHandlerUsesRequestHandler() {
        new MCRSolrQueryURIResolver().resolve("solr:requestHandler:find:q=%2BobjectType%3Adocument", null);

        assertEquals(List.of(new RecordedRequest("main", "/find", "+objectType:document")), REQUESTS);
    }

    @Test
    public void resolveWithCoreAndRequestHandlerUsesRequestHandlerOfCore() {
        new MCRSolrQueryURIResolver().resolve("solr:other:requestHandler:browse-inventory:q=%2BobjectType%3Adocument",
            null);

        assertEquals(List.of(new RecordedRequest("other", "/browse-inventory", "+objectType:document")), REQUESTS);
    }

    private record RecordedRequest(String index, String path, String query) {
    }

    public static class RecordingIndexRegistry implements MCRSolrIndexRegistry {

        private final Map<String, MCRSolrIndex> indexes = Map.of(
            "main", new RecordingIndex("main"),
            "other", new RecordingIndex("other"));

        @Override
        public Optional<MCRSolrIndex> getIndex(String indexId) {
            return Optional.ofNullable(indexes.get(indexId));
        }

        @Override
        public List<MCRSolrIndex> getIndexByType(MCRSolrIndexType type) {
            return List.of();
        }

        @Override
        public Map<String, MCRSolrIndex> getIndexes() {
            return indexes;
        }

        @Override
        public void closeIndexes() {
        }

    }

    private record RecordingIndex(String name) implements MCRSolrIndex {

        @Override
        public String getName() {
            return name;
        }

        @Override
        public SolrClient getClient() {
            return new RecordingSolrClient(name);
        }

        @Override
        public SolrClient getBaseClient() {
            return getClient();
        }

        @Override
        public Set<MCRSolrIndexType> getIndexTypes() {
            return Set.of();
        }

        @Override
        public void close() {
        }

    }

    private static class RecordingSolrClient extends SolrClient {

        private final String index;

        RecordingSolrClient(String index) {
            this.index = index;
        }

        @Override
        public NamedList<Object> request(SolrRequest<?> request, String collection) {
            REQUESTS.add(new RecordedRequest(index, request.getPath(), request.getParams().get("q")));
            NamedList<Object> response = new NamedList<>();
            response.add("stream", new ByteArrayInputStream("<response/>".getBytes(StandardCharsets.UTF_8)));
            return response;
        }

        @Override
        public void close() {
        }

    }

}
