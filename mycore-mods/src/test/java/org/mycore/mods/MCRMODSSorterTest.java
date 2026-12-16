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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import org.jdom2.Element;
import org.jdom2.Text;
import org.junit.jupiter.api.Test;
import org.mycore.common.MCRConstants;
import org.mycore.test.MyCoReTest;

@MyCoReTest
public class MCRMODSSorterTest {

    static final List<String> EXPECTED_ORDER = List.of("genre", "typeOfResource", "titleInfo", "name",
        "originInfo", "physicalDescription", "language", "identifier", "classification", "subject", "location",
        "abstract", "accessCondition", "note", "relatedItem", "part", "extension", "recordInfo",
        // unknown elements: alphabetically at the end
        "tableOfContents", "targetAudience");

    static Element modsElement(String name) {
        return new Element(name, MCRConstants.MODS_NAMESPACE);
    }

    static List<String> childNames(Element mods) {
        return mods.getChildren().stream().map(Element::getName).toList();
    }

    @Test
    public void testSortsIntoCanonicalOrder() {
        List<String> shuffled = new ArrayList<>(EXPECTED_ORDER);
        Collections.shuffle(shuffled, new Random(4711));
        Element mods = modsElement("mods");
        shuffled.forEach(name -> mods.addContent(new Text("\n  ")).addContent(modsElement(name)));

        MCRMODSSorter.sort(mods);

        assertEquals(EXPECTED_ORDER, childNames(mods));
    }

    @Test
    public void testSortIsStableForSameName() {
        Element mods = modsElement("mods");
        mods.addContent(modsElement("name").setAttribute("id", "2"));
        mods.addContent(modsElement("titleInfo"));
        mods.addContent(modsElement("name").setAttribute("id", "1"));
        mods.addContent(modsElement("genre"));
        mods.addContent(modsElement("name").setAttribute("id", "3"));

        MCRMODSSorter.sort(mods);

        assertEquals(List.of("genre", "titleInfo", "name", "name", "name"), childNames(mods));
        assertEquals(List.of("2", "1", "3"),
            mods.getChildren("name", MCRConstants.MODS_NAMESPACE).stream().map(e -> e.getAttributeValue("id"))
                .toList());
    }
}
