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
import java.util.Map;

import org.mycore.common.config.MCRConfiguration2;
import org.mycore.common.config.annotation.MCRProperty;
import org.mycore.common.config.annotation.MCRRawProperties;

/**
 * Merges MODS elements that must occur only once per type.
 * So if they have the same name and the same values of the key attributes,
 * they are regarded to represent the same information.
 * <p>
 * The key attributes are configured by the optional list property <code>KeyAttributes</code>,
 * the default is <code>type</code>. A missing attribute counts as an empty value, unless another value
 * is configured by the optional property <code>KeyAttributeDefaults.[attribute]</code>:
 * <pre>
 * MCR.MODS.Merger.originInfo=org.mycore.mods.merger.MCRUniqueTypeMerger
 * MCR.MODS.Merger.originInfo.KeyAttributes=eventType
 * MCR.MODS.Merger.originInfo.KeyAttributeDefaults.eventType=publication
 * </pre>
 *
 * @author Frank Lützenkirchen
 */
public class MCRUniqueTypeMerger extends MCRMerger {

    private List<String> keyAttributes = List.of("type");

    private Map<String, String> keyAttributeDefaults = Map.of();

    @MCRProperty(name = "KeyAttributes", required = false)
    public void setKeyAttributes(String keyAttributes) {
        this.keyAttributes = MCRConfiguration2.splitValue(keyAttributes).toList();
    }

    @MCRRawProperties(namePattern = "KeyAttributeDefaults.*", required = false)
    public void setKeyAttributeDefaults(Map<String, String> keyAttributeDefaults) {
        this.keyAttributeDefaults = Map.copyOf(keyAttributeDefaults);
    }

    private List<String> getKey() {
        return keyAttributes.stream()
            .map(attribute -> element.getAttributeValue(attribute, keyAttributeDefaults.getOrDefault(attribute, "")))
            .toList();
    }

    @Override
    public boolean isProbablySameAs(MCRMerger other) {
        if (!sameElementName(other)) {
            return false;
        }
        return other instanceof MCRUniqueTypeMerger typeMerger && this.getKey().equals(typeMerger.getKey());
    }
}
