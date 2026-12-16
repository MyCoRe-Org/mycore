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

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jdom2.Element;
import org.mycore.common.config.MCRConfiguration2;

/**
 * Order of the top-level children of <code>mods:mods</code> (and <code>mods:relatedItem</code>).
 * <p>
 * The order is configured as a comma-separated list of element names in {@value #ORDER_PROPERTY}.
 * The default follows the order in which the MIR editors create new MODS records.
 * Elements not listed are sorted alphabetically by local name after all listed elements. Elements with the same
 * name are considered equal, so a stable sort keeps their relative order.
 * <p>
 * This is the single source of truth for {@link MCRMODSSorter} and {@link MCRMODSWrapper#addElement(Element)}.
 */
public final class MCRMODSElementOrder implements Comparator<Element> {

    /** Property holding the comma-separated list of MODS top-level element names. */
    public static final String ORDER_PROPERTY = "MCR.MODS.ElementOrder";

    private final Map<String, Integer> ranks = new HashMap<>();

    private final Comparator<Element> comparator = Comparator
        .comparingInt(this::rank)
        .thenComparing(Element::getName);

    /**
     * Creates an order from the given element names. If a name occurs more than once, its first position counts.
     *
     * @param elementNames local names of MODS top-level elements in the desired order
     */
    public MCRMODSElementOrder(List<String> elementNames) {
        for (String name : elementNames) {
            ranks.putIfAbsent(name, ranks.size());
        }
    }

    /**
     * @return the order configured in {@value #ORDER_PROPERTY}
     */
    public static MCRMODSElementOrder obtainInstance() {
        return InstanceHolder.INSTANCE;
    }

    private int rank(Element element) {
        return ranks.getOrDefault(element.getName(), ranks.size());
    }

    @Override
    public int compare(Element e1, Element e2) {
        return comparator.compare(e1, e2);
    }

    private static final class InstanceHolder {
        private static final MCRMODSElementOrder INSTANCE = new MCRMODSElementOrder(
            MCRConfiguration2.getOrThrow(ORDER_PROPERTY, MCRConfiguration2::splitValue).toList());
    }
}
