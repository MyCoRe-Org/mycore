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

import javax.xml.transform.Source;
import javax.xml.transform.URIResolver;

import org.jdom2.Element;
import org.jdom2.transform.JDOMSource;
import org.mycore.common.xml.MCRURIResolver;

/**
 * Provides functionality to sort MODS elements to the order defined by {@link MCRMODSElementOrder}.
 * The MODSSorter can be either used as URIResolver via
 * "sort:[...URI returning MODS...]"
 * or by invoking
 * MCRMODSSorter.sort( [JDOM Element with mods:mods] );
 *
 * @author Frank Lützenkirchen
 */
public class MCRMODSSorter implements URIResolver {

    @Override
    public Source resolve(String href, String base) {
        String subHref = href.substring(href.indexOf(':') + 1);
        Element mods = MCRURIResolver.obtainInstance().resolve(subHref);
        sort(mods);
        return new JDOMSource(mods);
    }

    /**
     * Sorts the children of the given element into the order defined by {@link MCRMODSElementOrder}.
     * The sort is stable: elements with the same name keep their relative order.
     *
     * @param mods <code>mods:mods</code> or <code>mods:relatedItem</code> element
     */
    public static void sort(Element mods) {
        mods.sortChildren(MCRMODSElementOrder.obtainInstance());
    }
}
