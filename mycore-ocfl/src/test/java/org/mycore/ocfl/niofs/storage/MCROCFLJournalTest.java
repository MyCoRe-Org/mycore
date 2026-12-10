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

package org.mycore.ocfl.niofs.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class MCROCFLJournalTest {

    private static final String FAILING_ENTRY = "fail";

    @TempDir
    Path tempDir;

    @Test
    public void compact() throws IOException {
        Path journalFile = tempDir.resolve("journal");
        try (MCROCFLJournal<String> journal = newJournal(journalFile)) {
            journal.append("a");
            journal.append("b");
            journal.append("c");

            journal.compact(() -> List.of("c"));
            journal.append("d");
        }
        assertEquals(List.of("c", "d"), Files.readAllLines(journalFile));
        assertEquals(List.of(journalFile), listFiles(), "no temporary file should be left");
    }

    @Test
    public void appendAll() throws IOException {
        Path journalFile = tempDir.resolve("journal");
        try (MCROCFLJournal<String> journal = newJournal(journalFile)) {
            journal.append("a");
            journal.appendAll(List.of("b", "c"));
            journal.appendAll(List.of());
            journal.append("d");
        }
        assertEquals(List.of("a", "b", "c", "d"), Files.readAllLines(journalFile));
    }

    /**
     * A failed compaction must neither leave a temporary file nor the journal closed.
     */
    @Test
    public void compactFailure() throws IOException {
        Path journalFile = tempDir.resolve("journal");
        try (MCROCFLJournal<String> journal = newJournal(journalFile)) {
            journal.append("a");

            assertThrows(IllegalStateException.class, () -> journal.compact(() -> List.of("a", FAILING_ENTRY)));
            journal.append("b");
        }
        assertEquals(List.of("a", "b"), Files.readAllLines(journalFile));
        assertEquals(List.of(journalFile), listFiles(), "no temporary file should be left");
    }

    private static MCROCFLJournal<String> newJournal(Path journalFile) throws IOException {
        MCROCFLJournal<String> journal = new MCROCFLJournal<>(journalFile, entry -> {
            if (FAILING_ENTRY.equals(entry)) {
                throw new IllegalStateException("serialization failed");
            }
            return entry;
        }, line -> line);
        journal.open(entry -> {
        });
        return journal;
    }

    private List<Path> listFiles() throws IOException {
        try (Stream<Path> files = Files.list(tempDir)) {
            return files.toList();
        }
    }

}
