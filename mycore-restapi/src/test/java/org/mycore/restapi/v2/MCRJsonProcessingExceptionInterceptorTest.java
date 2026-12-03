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

package org.mycore.restapi.v2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.function.BiConsumer;

import org.glassfish.jersey.jackson.JacksonFeature;
import org.glassfish.jersey.server.ResourceConfig;
import org.glassfish.jersey.server.ServerProperties;
import org.glassfish.jersey.test.JerseyTest;
import org.junit.Test;

import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.InvalidDefinitionException;
import com.fasterxml.jackson.jakarta.rs.json.JacksonXmlBindJsonProvider;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.client.Entity;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

public class MCRJsonProcessingExceptionInterceptorTest {

    @Test
    public void invalidJsonShouldBeBadRequest() throws Exception {
        assertBadRequest("{\"name\": ", "request body is not valid JSON");
    }

    @Test
    public void typeMismatchShouldBeBadRequest() throws Exception {
        assertBadRequest("{\"count\": \"abc\"}", "request body has an invalid value at /count");
    }

    @Test
    public void nestedTypeMismatchShouldBeBadRequest() throws Exception {
        assertBadRequest("{\"items\": [{\"count\": 1}, {\"count\": \"abc\"}]}",
            "request body has an invalid value at /items/1/count");
    }

    @Test
    public void unknownPropertyShouldBeBadRequest() throws Exception {
        assertBadRequest("{\"a/b\": 1}", "request body contains unknown property /a~1b");
    }

    @Test
    public void wrongStructureShouldBeBadRequest() throws Exception {
        assertBadRequest("[]", "request body does not match the expected structure");
    }

    @Test
    public void readDefinitionErrorShouldStayServerError() throws Exception {
        forEachSetup((setup, jersey) -> {
            try (Response response = jersey.target("body/undeserializable").request(MediaType.APPLICATION_JSON)
                .post(Entity.json("{\"value\": \"a\"}"))) {
                assertEquals(setup, Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
                JsonNode error = new ObjectMapper().readTree(response.readEntity(String.class));
                assertEquals(setup, InvalidDefinitionException.class.getName(), error.path("detail").asText());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    @Test
    public void validBodyShouldBeRead() throws Exception {
        forEachSetup((setup, jersey) -> {
            try (Response response = jersey.target("body").request(MediaType.APPLICATION_JSON)
                .post(Entity.json("{\"name\": \"a\", \"count\": 1, \"items\": [{\"count\": 2}]}"))) {
                assertEquals(setup, Response.Status.OK.getStatusCode(), response.getStatus());
                Body body = response.readEntity(Body.class);
                assertEquals(setup, new Body("a", 1, List.of(new Item(2))), body);
            }
        });
    }

    @Test
    public void writeErrorShouldStayServerError() throws Exception {
        forEachSetup((setup, jersey) -> {
            try (Response response = jersey.target("body").request(MediaType.APPLICATION_JSON).get()) {
                assertEquals(setup, Response.Status.INTERNAL_SERVER_ERROR.getStatusCode(), response.getStatus());
                assertTrue(setup, MediaType.APPLICATION_JSON_TYPE.isCompatible(response.getMediaType()));
                JsonNode error = new ObjectMapper().readTree(response.readEntity(String.class));
                assertEquals(setup, JsonMappingException.class.getName(), error.path("detail").asText());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void assertBadRequest(String body, String message) throws Exception {
        forEachSetup((setup, jersey) -> {
            try (Response response = jersey.target("body").request(MediaType.APPLICATION_JSON)
                .post(Entity.json(body))) {
                assertEquals(setup, Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
                assertTrue(setup, MediaType.APPLICATION_JSON_TYPE.isCompatible(response.getMediaType()));
                JsonNode error = new ObjectMapper().readTree(response.readEntity(String.class));
                assertEquals(setup, MCRErrorCodeConstants.INVALID_REQUEST_BODY, error.path("errorCode").asText());
                assertEquals(setup, message, error.path("message").asText());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void forEachSetup(BiConsumer<String, JerseyTest> check) throws Exception {
        for (boolean jerseyJackson : new boolean[] { false, true }) {
            JerseyTest jersey = new JerseyTest(new BodyApplication(jerseyJackson)) {
            };
            jersey.setUp();
            try {
                check.accept(jerseyJackson ? "with JacksonFeature" : "without JacksonFeature", jersey);
            } finally {
                jersey.tearDown();
            }
        }
    }

    public record Item(int count) {
    }

    public record Body(String name, int count, List<Item> items) {
    }

    public static class Unwritable {

        public String getValue() {
            throw new IllegalStateException("cannot write");
        }
    }

    public static final class Undeserializable {

        public Undeserializable(String first, String second) {
        }
    }

    @Path("body")
    public static class BodyResource {

        @POST
        @Path("undeserializable")
        @Consumes(MediaType.APPLICATION_JSON)
        public Response postUndeserializable(Undeserializable body) {
            return Response.noContent().build();
        }

        @POST
        @Consumes(MediaType.APPLICATION_JSON)
        @Produces(MediaType.APPLICATION_JSON)
        public Body post(Body body) {
            return body;
        }

        @GET
        @Produces(MediaType.APPLICATION_JSON)
        public Unwritable get() {
            return new Unwritable();
        }
    }

    private static class BodyApplication extends ResourceConfig {

        BodyApplication(boolean jerseyJackson) {
            register(BodyResource.class);
            register(MCRExceptionMapper.class);
            register(MCRErrorResponseMediaTypeFilter.class);
            register(MCRJsonProcessingExceptionInterceptor.class);
            register(JacksonXmlBindJsonProvider.class);
            if (jerseyJackson) {
                register(JacksonFeature.class);
            } else {
                property(ServerProperties.FEATURE_AUTO_DISCOVERY_DISABLE, true);
            }
        }
    }
}
