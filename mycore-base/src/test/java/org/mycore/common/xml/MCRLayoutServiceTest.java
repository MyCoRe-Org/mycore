/*
 * This file is part of ***  M y C o R e  ***
 * See http://www.mycore.de/ for details.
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


package org.mycore.common.xml;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.jdom2.Document;
import org.jdom2.Element;
import org.junit.Assert;
import org.junit.Test;
import org.mycore.access.MCRAccessManager;
import org.mycore.access.MCRAccessMock;
import org.mycore.common.MCRException;
import org.mycore.common.MCRTestCase;
import org.mycore.common.content.MCRContent;
import org.mycore.common.content.MCRJDOMContent;
import org.mycore.common.content.transformer.MCRToPrettyXML;
import org.mycore.common.xsl.MCRParameterCollector;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class MCRLayoutServiceTest extends MCRTestCase {

    private static final String DOC_TYPE = "test";

    private static final String TRANSFORMER_ID = "test-internal";

    private static final String RULE_ID = "transformer:" + TRANSFORMER_ID;

    @Override
    public void tearDown() throws Exception {
        super.tearDown();
        MCRAccessMock.clearCheckPermissionCallsList();
        MCRAccessMock.setMethodResult(true);
    }

    @Test
    public void selectedTransformerForbidden() {
        MCRAccessMock.setMethodResult(false);

        Assert.assertThrows(MCRException.class,
            () -> MCRLayoutService.getContentTransformer(DOC_TYPE, getParameter("Transformer", TRANSFORMER_ID)));
        assertReadCall(RULE_ID);
    }

    @Test
    public void selectedTransformerAllowed() {
        MCRAccessMock.setMethodResult(true);

        Assert.assertTrue(MCRLayoutService.getContentTransformer(DOC_TYPE,
            getParameter("Transformer", TRANSFORMER_ID)) instanceof MCRToPrettyXML);
        assertReadCall(RULE_ID);
    }

    @Test
    public void selectedStyleForbidden() {
        MCRAccessMock.setMethodResult(false);

        Assert.assertThrows(MCRException.class,
            () -> MCRLayoutService.getContentTransformer(DOC_TYPE, getParameter("Style", "internal")));
        assertReadCall(RULE_ID);
    }

    @Test
    public void defaultTransformerNotChecked() {
        MCRAccessMock.setMethodResult(false);

        Assert.assertTrue(MCRLayoutService.getContentTransformer(DOC_TYPE,
            new MCRParameterCollector()) instanceof MCRToPrettyXML);
        Assert.assertTrue("Default transformer should not be checked",
            MCRAccessMock.getCheckPermissionCalls().isEmpty());
    }

    @Test
    public void transformedContentForbidden() throws Exception {
        MCRAccessMock.setMethodResult(false);
        HttpServletRequest request = mockRequest(TRANSFORMER_ID);
        HttpServletResponse response = mock(HttpServletResponse.class);

        MCRContent result = MCRLayoutService.instance().getTransformedContent(request, response, getSource());

        Assert.assertNull(result);
        verify(response).sendError(eq(HttpServletResponse.SC_FORBIDDEN), anyString());
        assertReadCall(RULE_ID);
    }

    @Test
    public void transformedContentAllowed() throws Exception {
        MCRAccessMock.setMethodResult(true);
        HttpServletRequest request = mockRequest(TRANSFORMER_ID);
        HttpServletResponse response = mock(HttpServletResponse.class);

        MCRContent result = MCRLayoutService.instance().getTransformedContent(request, response, getSource());

        Assert.assertNotNull(result);
        verify(response, never()).sendError(eq(HttpServletResponse.SC_FORBIDDEN), anyString());
        assertReadCall(RULE_ID);
    }

    private static MCRParameterCollector getParameter(String name, String value) {
        MCRParameterCollector parameter = new MCRParameterCollector();
        parameter.setParameter(name, value);
        return parameter;
    }

    private static MCRContent getSource() {
        return new MCRJDOMContent(new Document(new Element(DOC_TYPE)));
    }

    private static HttpServletRequest mockRequest(String transformerId) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getParameterNames()).thenReturn(Collections.enumeration(List.of("XSL.Transformer")));
        when(request.getParameter("XSL.Transformer")).thenReturn(transformerId);
        when(request.getAttributeNames()).thenReturn(Collections.emptyEnumeration());
        when(request.getRequestURI()).thenReturn("/receive/test");
        when(request.getServletPath()).thenReturn("/receive");
        when(request.getPathInfo()).thenReturn("/test");
        return request;
    }

    private static void assertReadCall(String id) {
        Assert.assertEquals("There should be a call to the access strategy", 1,
            MCRAccessMock.getCheckPermissionCalls().size());
        Assert.assertEquals("The call should be made with permission read", MCRAccessManager.PERMISSION_READ,
            MCRAccessMock.getCheckPermissionCalls().get(0).getPermission());
        Assert.assertEquals("The call should be made with the id " + id, id,
            MCRAccessMock.getCheckPermissionCalls().get(0).getId());
    }

    @Override
    protected Map<String, String> getTestProperties() {
        Map<String, String> testProperties = super.getTestProperties();
        testProperties.put("MCR.Access.Class", MCRAccessMock.class.getName());
        testProperties.put("MCR.baseurl", "http://localhost/");
        testProperties.put("MCR.ContentTransformer." + TRANSFORMER_ID + ".Class", MCRToPrettyXML.class.getName());
        testProperties.put("MCR.ContentTransformer." + DOC_TYPE + ".Class", MCRToPrettyXML.class.getName());
        return testProperties;
    }
}
