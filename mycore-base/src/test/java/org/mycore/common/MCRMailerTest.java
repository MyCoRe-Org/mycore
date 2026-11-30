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

package org.mycore.common;

import static org.junit.Assert.assertEquals;

import java.net.URI;
import java.nio.file.Path;

import org.junit.Test;

public class MCRMailerTest extends MCRTestCase {

    @Test
    public void getFileNameDecodesPath() throws Exception {
        URI uri = Path.of("/tmp/upload/Antrag Müller.pdf").toUri();
        assertEquals("Antrag Müller.pdf", MCRMailer.getFileName(uri));
    }

    @Test
    public void getFileNameUsesLastSegment() throws Exception {
        assertEquals("file.pdf", MCRMailer.getFileName(new URI("https://example.org/a/b/file.pdf?x=1")));
    }

    @Test
    public void getFileNameHandlesOpaqueUris() throws Exception {
        assertEquals("file.pdf", MCRMailer.getFileName(new URI("jar:file:/tmp/archive.jar!/dir/file.pdf")));
    }
}
