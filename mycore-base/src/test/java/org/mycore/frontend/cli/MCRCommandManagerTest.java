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

package org.mycore.frontend.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mycore.common.MCRTestConfiguration;
import org.mycore.common.MCRTestProperty;
import org.mycore.frontend.cli.annotation.MCRCommandGroup;
import org.mycore.test.MyCoReTest;

@MyCoReTest
@MCRTestConfiguration(properties = {
    @MCRTestProperty(key = "MCR.CLI.Classes.Internal", empty = true)
})
public class MCRCommandManagerTest {

    @Test
    public void commandsAreNotSharedBetweenManagers() {
        MCRCommandManager cliManager = new MCRCommandManager();
        MCRCommandManager otherManager = new MCRCommandManager() {
            @Override
            protected void initBuiltInCommands() {
                addAnnotatedCLIClass(TestCommands.class);
            }
        };

        assertEquals(Set.of("Basic Commands"), cliManager.getCommands().keySet());
        assertEquals(Set.of("Test Commands"), otherManager.getCommands().keySet());
    }

    @Test
    public void commandsCannotBeModified() {
        MCRCommandManager manager = new MCRCommandManager();

        assertThrows(UnsupportedOperationException.class, () -> manager.getCommands().put("test", List.of()));
    }

    @MCRCommandGroup(name = "Test Commands")
    public static class TestCommands {

        @org.mycore.frontend.cli.annotation.MCRCommand(syntax = "test command", help = "just a test command.")
        public static void testCommand() {
        }

    }

}
