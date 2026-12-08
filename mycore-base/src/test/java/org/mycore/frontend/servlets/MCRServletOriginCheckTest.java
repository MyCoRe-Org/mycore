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


package org.mycore.frontend.servlets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Set;

import org.junit.Test;
import org.mycore.common.MCRTestCase;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;

@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.Servlet.OriginCheck.Methods", string = "POST"),
    @MCRTestProperty(key = "MCR.Servlet.GetServlet.OriginCheck.Methods", string = "get, post"),
    @MCRTestProperty(key = "MCR.Servlet.DisabledServlet.OriginCheck.Methods", string = "GET,POST"),
    @MCRTestProperty(key = "MCR.Servlet.DisabledServlet.OriginCheck.Disabled", string = "true")
})
public class MCRServletOriginCheckTest extends MCRTestCase {

    @Test
    public void testOriginCheckMethods() {
        assertEquals(Set.of("POST"), MCRServlet.getOriginCheckMethods("DefaultServlet"));
        assertEquals(Set.of("GET", "POST"), MCRServlet.getOriginCheckMethods("GetServlet"));
        assertEquals(Set.of(), MCRServlet.getOriginCheckMethods("DisabledServlet"));
    }

    @Test
    public void testOriginCheckRequired() {
        assertTrue(MCRServlet.isOriginCheckRequired(Set.of("POST"), "POST"));
        assertFalse(MCRServlet.isOriginCheckRequired(Set.of("POST"), "GET"));
        assertFalse(MCRServlet.isOriginCheckRequired(Set.of("POST"), "HEAD"));
        assertTrue(MCRServlet.isOriginCheckRequired(Set.of("GET", "POST"), "GET"));
        assertTrue(MCRServlet.isOriginCheckRequired(Set.of("GET", "POST"), "HEAD"));
        assertFalse(MCRServlet.isOriginCheckRequired(Set.of(), "POST"));
    }
}
