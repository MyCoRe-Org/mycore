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

package org.mycore.mods;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.net.URL;
import java.util.List;

import org.jdom2.Attribute;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.Namespace;
import org.jdom2.filter.Filters;
import org.jdom2.xpath.XPathFactory;
import org.junit.jupiter.api.Test;
import org.mycore.common.config.MCRConfiguration2;
import org.mycore.common.content.MCRURLContent;
import org.mycore.common.xml.MCRXMLParserFactory;
import org.mycore.test.MyCoReTest;

@MyCoReTest
public class MCRMODSElementOrderTest {

    private static final String MODS_XSD = "/xsd/mods-3-8.xsd";

    @Test
    public void testDefaultOrderContainsAllModsTopLevelElements() throws IOException, JDOMException {
        List<String> modsTopLevelElements = readModsTopLevelElements();
        assertEquals(20, modsTopLevelElements.size(), "MODS 3.8 has 20 top-level elements");

        List<String> defaultOrder = MCRConfiguration2
            .getOrThrow(MCRMODSElementOrder.ORDER_PROPERTY, MCRConfiguration2::splitValue).toList();

        assertEquals(modsTopLevelElements, defaultOrder.stream().sorted().toList(),
            "every MODS top-level element must be listed exactly once: " + defaultOrder);
    }

    @Test
    public void testCustomOrder() {
        MCRMODSElementOrder order = new MCRMODSElementOrder(List.of("titleInfo", "genre"));
        Element mods = MCRMODSSorterTest.modsElement("mods");
        List.of("note", "genre", "abstract", "titleInfo").forEach(name -> mods.addContent(
            MCRMODSSorterTest.modsElement(name)));

        mods.sortChildren(order);

        assertEquals(List.of("titleInfo", "genre", "abstract", "note"), MCRMODSSorterTest.childNames(mods));
    }

    private static List<String> readModsTopLevelElements() throws IOException, JDOMException {
        URL xsd = MCRMODSElementOrderTest.class.getResource(MODS_XSD);
        Element schema = MCRXMLParserFactory.getNonValidatingParser().parseXML(new MCRURLContent(xsd))
            .getRootElement();
        Namespace xs = Namespace.getNamespace("xs", "http://www.w3.org/2001/XMLSchema");
        return XPathFactory.instance()
            .compile("xs:group[@name='modsGroup']//xs:element/@ref", Filters.attribute(), null, xs)
            .evaluate(schema).stream()
            .map(Attribute::getValue)
            .sorted()
            .toList();
    }
}
