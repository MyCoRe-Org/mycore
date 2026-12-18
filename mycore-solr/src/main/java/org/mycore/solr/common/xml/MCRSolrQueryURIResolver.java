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

import java.io.InputStream;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.transform.Source;
import javax.xml.transform.URIResolver;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.common.params.ModifiableSolrParams;
import org.mycore.common.MCRException;
import org.mycore.common.content.MCRByteContent;
import org.mycore.solr.MCRSolrIndex;
import org.mycore.solr.MCRSolrIndexRegistry;
import org.mycore.solr.MCRSolrIndexRegistryManager;
import org.mycore.solr.MCRSolrUtils;
import org.mycore.solr.search.MCRSolrSearchUtils;

/**
 * {@link URIResolver} that executes a Solr query and returns the raw XML response as a source.
 */
public class MCRSolrQueryURIResolver implements URIResolver {

    public static final String QUERY_GROUP_NAME = "query";

    public static final String CORE_GROUP_NAME = "core";

    private static final String REQUEST_HANDLER_QUALIFIER = "requestHandler";

    public static final String REQUEST_HANDLER_GROUP_NAME = REQUEST_HANDLER_QUALIFIER;

    // not allowed chars for cores are / \ and : according to
    // https://stackoverflow.com/questions/29977519/what-makes-an-invalid-core-name
    // assume they are the same for the requestHandler
    private static final Pattern URI_PATTERN = Pattern
        .compile("\\Asolr:((?!" + REQUEST_HANDLER_QUALIFIER + ")(?<" + CORE_GROUP_NAME + ">[^/:\\\\]+):)?("
            + REQUEST_HANDLER_QUALIFIER + ":(?<" + REQUEST_HANDLER_GROUP_NAME + ">[^/:\\\\]+):)?(?<"
            + QUERY_GROUP_NAME + ">.+)\\z");

    private static final Logger LOGGER = LogManager.getLogger();

    /**
     * Resolves the given Solr query and returns the raw XML response as a source.
     * <p>If no core is specified, the main Solr index is used. If no request handler is specified,
     * {@code /select} is used.
     * <p>URI Syntax:
     * <pre>
     *   &lt;scheme&gt;:{query}
     *   &lt;scheme&gt;:{core}:{query}
     *   &lt;scheme&gt;:requestHandler:{handler}:{query}
     *   &lt;scheme&gt;:{core}:requestHandler:{handler}:{query}
     * </pre>
     * <p>Example request:
     * <pre>
     *   solr:q=%2BobjectType%3Adocument
     *   solr:mycore:q=%2BobjectType%3Adocument
     *   solr:requestHandler:browse-inventory:q=%2BobjectType%3Adocument
     *   solr:mycore:requestHandler:browse-inventory:q=%2BobjectType%3Adocument
     * </pre>
     * <p>Example response:
     * <pre>{@code
     *   <response>
     *     <result name="response" numFound="1">
     *       <doc>
     *         <str name="id">mcr_document_00000001</str>
     *       </doc>
     *     </result>
     *   </response>
     * }</pre>
     *
     * @param href the URI in the syntax above to resolve
     * @param base the base URI of the calling stylesheet (unused)
     * @return a {@link Source} wrapping the raw Solr XML response
     * @throws MCRException if the URI does not match the expected pattern or the query is empty
     */
    @Override
    public Source resolve(String href, String base) {
        Matcher matcher = URI_PATTERN.matcher(href);

        if (!matcher.matches()) {
            printMismatchWarning(href);
            throw new MCRException("Did not understand uri: " + href);
        }
        Optional<String> core = Optional.ofNullable(matcher.group(CORE_GROUP_NAME));
        String requestHandler = Optional.ofNullable(matcher.group(REQUEST_HANDLER_GROUP_NAME))
            .map("/"::concat)
            .orElse("/select");
        Optional<String> query = Optional.ofNullable(matcher.group(QUERY_GROUP_NAME));

        if (query.isEmpty()) {
            throw new IllegalArgumentException("Empty query for: " + href);
        }

        MCRSolrIndexRegistry ir = MCRSolrIndexRegistryManager.obtainRegistry();
        SolrClient client = core.flatMap(ir::getIndex)
            .map(MCRSolrIndex::getClient)
            .orElseGet(() -> ir.requireMainIndex().getClient());

        ModifiableSolrParams params = MCRSolrUtils.parseQueryString(query.get());
        try {
            InputStream inputStream = MCRSolrSearchUtils.streamRawXML(client, requestHandler, params);
            MCRByteContent result = new MCRByteContent(inputStream.readAllBytes());
            result.setSystemId(href);
            return result.getSource();
        } catch (Exception exc) {
            throw new IllegalArgumentException("Error while executing solr request for query " + href, exc);
        }
    }

    private void printMismatchWarning(String href) {
        LOGGER.warn(
            "The uri {} is probably not encoded correctly. See (MCR-2872) or the javadoc of MCRSolrQueryResolver.",
            href);
    }

}
