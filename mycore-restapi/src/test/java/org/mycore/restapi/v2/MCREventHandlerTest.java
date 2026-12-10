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
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mycore.common.MCRTestCase;
import org.mycore.common.events.MCREvent;
import org.mycore.datamodel.common.MCRLinkTableInterface;
import org.mycore.datamodel.niofs.MCRPath;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import jakarta.servlet.ServletContext;
import jakarta.ws.rs.sse.OutboundSseEvent;
import jakarta.ws.rs.sse.Sse;
import jakarta.ws.rs.sse.SseBroadcaster;

public class MCREventHandlerTest extends MCRTestCase {

    @Test
    public void testPathDeletedWithoutAttributes() {
        SseBroadcaster broadcaster = mock(SseBroadcaster.class);
        OutboundSseEvent.Builder builder = mock(OutboundSseEvent.Builder.class, RETURNS_SELF);
        OutboundSseEvent sseEvent = mock(OutboundSseEvent.class);
        when(builder.build()).thenReturn(sseEvent);
        Sse sse = mock(Sse.class);
        when(sse.newEventBuilder()).thenReturn(builder);
        ServletContext context = mock(ServletContext.class);
        when(context.getMimeType(anyString())).thenReturn("application/pdf");

        MCRPath path = mock(MCRPath.class);
        when(path.getOwner()).thenReturn("junit_derivate_00000001");
        when(path.getOwnerRelativePath()).thenReturn("/file.pdf");
        when(path.getFileName()).thenReturn(Paths.get("file.pdf"));

        MCREvent evt = new MCREvent(MCREvent.ObjectType.PATH, MCREvent.EventType.DELETE);
        evt.put(MCREvent.PATH_KEY, path);

        MCREventHandler.MCRPathHandler handler = new MCREventHandler.MCRPathHandler(broadcaster, sse,
            Function.identity(), context);
        handler.doHandleEvent(evt);

        verify(broadcaster).broadcast(sseEvent);
        ArgumentCaptor<String> data = ArgumentCaptor.forClass(String.class);
        verify(builder).data(data.capture());
        JsonObject file = JsonParser.parseString(data.getValue()).getAsJsonObject();
        assertEquals("junit_derivate_00000001", file.get("derivate").getAsString());
        assertEquals("junit_mods_00000001", file.get("object").getAsString());
        assertFalse(file.has("md5"));
        assertFalse(file.has("size"));
    }

    @Override
    protected Map<String, String> getTestProperties() {
        Map<String, String> testProperties = super.getTestProperties();
        Path baseDir = junitFolder.getRoot().toPath();
        testProperties.put("MCR.Metadata.Store.BaseDir", baseDir.resolve("store").toString());
        testProperties.put("MCR.Metadata.Store.SVNBase", baseDir.resolve("svn").toUri().toString());
        testProperties.put("MCR.Metadata.Type.mods", "true");
        testProperties.put("MCR.Metadata.Type.derivate", "true");
        testProperties.put("MCR.Persistence.LinkTable.Store.Class", TestLinkTableStore.class.getName());
        return testProperties;
    }

    public static class TestLinkTableStore implements MCRLinkTableInterface {

        @Override
        public void create(String from, String to, String type, String attr) {
        }

        @Override
        public void delete(String from, String to, String type) {
        }

        @Override
        public int countTo(String fromtype, String to, String type, String restriction) {
            return 0;
        }

        @Override
        public Map<String, Number> getCountedMapOfMCRTO(String mcrtoPrefix) {
            return Collections.emptyMap();
        }

        @Override
        public Collection<String> getSourcesOf(String to, String type) {
            return List.of("junit_mods_00000001");
        }

        @Override
        public Collection<String> getDestinationsOf(String from, String type) {
            return Collections.emptyList();
        }

    }

}
