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

package org.mycore.webcli.cli;

import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import org.apache.logging.log4j.LogManager;
import org.mycore.frontend.cli.MCRBasicCommands;
import org.mycore.frontend.cli.MCRCommand;
import org.mycore.frontend.cli.MCRCommandManager;
import org.mycore.frontend.cli.annotation.MCRCommandGroup;

/**
 * @author Thomas Scheffler (yagee)
 *
 */
public class MCRWebCLICommandManager extends MCRCommandManager {

    private static final String CLI_BASIC_COMMANDS_GROUP = MCRBasicCommands.class
        .getAnnotation(MCRCommandGroup.class).name();

    public MCRWebCLICommandManager() {
        initCommands();
    }

    @Override
    protected void handleInitException(Exception ex) {
        LogManager.getLogger(getClass()).error("Exception while initializing commands.", ex);
    }

    @Override
    protected void initBuiltInCommands() {
        addAnnotatedCLIClass(MCRBasicWebCLICommands.class);
    }

    public SortedMap<String, List<MCRCommand>> getCommandsMap() {
        SortedMap<String, List<MCRCommand>> commands = new TreeMap<>(getKnownCommands());
        commands.remove(CLI_BASIC_COMMANDS_GROUP);
        return commands;
    }

}
