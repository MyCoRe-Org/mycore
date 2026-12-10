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

package org.mycore.mods.merger;

import java.util.List;

import org.mycore.common.config.MCRConfiguration2;
import org.mycore.common.config.annotation.MCRProperty;

/**
 * Merges MODS elements that must occur only once per type.
 * So if they have the same name and the same values of the key attributes,
 * they are regarded to represent the same information.
 * A missing attribute counts as an empty value.
 * <p>
 * The key attributes are configured by the optional list property <code>Attributes</code>,
 * the default is <code>type</code>:
 * <pre>
 * MCR.MODS.Merger.originInfo=org.mycore.mods.merger.MCRUniqueTypeMerger
 * MCR.MODS.Merger.originInfo.Attributes=eventType
 * </pre>
 *
 * @author Frank Lützenkirchen
 */
public class MCRUniqueTypeMerger extends MCRMerger {

    private List<String> attributes = List.of("type");

    @MCRProperty(name = "Attributes", required = false)
    public void setAttributes(String attributes) {
        this.attributes = MCRConfiguration2.splitValue(attributes).toList();
    }

    private List<String> getKey() {
        return attributes.stream().map(attribute -> this.element.getAttributeValue(attribute, "")).toList();
    }

    @Override
    public boolean isProbablySameAs(MCRMerger other) {
        if (!sameElementName(other)) {
            return false;
        }
        return other instanceof MCRUniqueTypeMerger typeMerger && this.getKey().equals(typeMerger.getKey());
    }
}
