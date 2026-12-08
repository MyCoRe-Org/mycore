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

package org.mycore.common.content.transformer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URL;

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.junit.jupiter.api.Test;
import org.mycore.common.MCRClassTools;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.common.content.MCRContent;
import org.mycore.common.content.MCRJDOMContent;
import org.mycore.common.content.MCRURLContent;
import org.mycore.common.xml.MCRXMLHelper;
import org.mycore.test.MyCoReTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@MyCoReTest
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.ContentTransformer.xsonify-test.Class", classNameOf = MCRXsonifyTransformer.class),
    @MCRTestProperty(key = "MCR.ContentTransformer.xsonify-test.Schema", string = "datamodel-test.xsd"),
    @MCRTestProperty(key = "MCR.ContentTransformer.xsonify-test.Namespaces.xsi",
        string = "http://www.w3.org/2001/XMLSchema-instance")
})
public class MCRXsonifyTransformerTest {

    @Test
    public void xml2json() throws Exception {
        MCRContent json = getTransformer().transform(getTestObject());

        assertEquals("application/json", json.getMimeType());
        JsonNode node = new ObjectMapper().readTree(json.asString());
        assertEquals("mcr_test_01", node.get("@ID").asText());
        assertEquals("JUnit Test object 1",
            node.get("metadata").get("def.textfield").get("textfield").get(0).get("$").asText());
    }

    @Test
    public void roundTrip() throws Exception {
        MCRContent xml = getTestObject();
        MCRXsonifyTransformer transformer = getTransformer();

        MCRContent json = transformer.transform(xml);
        MCRContent result = transformer.transform(json);

        assertEquals("text/xml", result.getMimeType());
        Document expected = xml.asXML();
        Document actual = result.asXML();
        assertTrue(MCRXMLHelper.deepEqual(expected, actual),
            "round trip changed the document:\n" + result.asString());
    }

    @Test
    public void roundTripWithSpecialCharacters() throws Exception {
        Document document = getTestObject().asXML();
        Element textfield = document.getRootElement().getChild("metadata").getChild("def.textfield")
            .getChild("textfield");
        textfield.setText("Science & Technology: <tags> \"quoted\"");
        textfield.setAttribute("lang", "de", Namespace.XML_NAMESPACE);
        MCRContent xml = new MCRJDOMContent(document);
        MCRXsonifyTransformer transformer = getTransformer();

        MCRContent result = transformer.transform(transformer.transform(xml));

        // asXML() fails if the transformer didn't escape the text
        assertTrue(MCRXMLHelper.deepEqual(document, result.asXML()),
            "round trip changed the document:\n" + result.asString());
    }

    private static MCRXsonifyTransformer getTransformer() {
        return (MCRXsonifyTransformer) MCRContentTransformerFactory.getTransformer("xsonify-test");
    }

    private static MCRContent getTestObject() {
        URL url = MCRClassTools.getClassLoader().getResource("mcr_test_01.xml");
        MCRContent content = new MCRURLContent(url);
        content.setMimeType("text/xml");
        return content;
    }

}
