package schnerry.seymouranalyzer.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AtomicFilesTest {
    @TempDir
    Path directory;

    @Test
    void createsAndReplacesCompleteUtf8Files() throws Exception {
        Path file = directory.resolve("nested/data.json");
        AtomicFiles.write(file, writer -> writer.write("{\"name\":\"Äpfel\"}"));
        assertEquals("{\"name\":\"Äpfel\"}", Files.readString(file));
        AtomicFiles.write(file, writer -> writer.write("{}"));
        assertEquals("{}", Files.readString(file));
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count());
        }
    }

    @Test
    void partialWriteAndSerializationErrorsPreserveOriginalAndRemoveTemporaryFiles() throws Exception {
        Path file = directory.resolve("data.json");
        Files.writeString(file, "original");
        assertThrows(IOException.class, () -> AtomicFiles.write(file, writer -> {
            writer.write("partial");
            throw new IOException("Disk failure");
        }));
        assertThrows(IllegalStateException.class, () -> AtomicFiles.write(file, writer -> {
            writer.write("partial");
            throw new IllegalStateException("Serialization failure");
        }));
        assertOriginalOnly(file);
    }

    @Test
    void failedReplacementAndUnsupportedAtomicMovesPreserveOriginal() throws Exception {
        Path file = directory.resolve("data.json");
        Files.writeString(file, "original");
        assertThrows(IOException.class, () -> AtomicFiles.write(file, writer -> writer.write("new"), (from, to) -> {
            assertEquals("new", Files.readString(from));
            assertEquals("original", Files.readString(to));
            throw new IOException("Replacement denied");
        }));
        assertThrows(AtomicMoveNotSupportedException.class,
            () -> AtomicFiles.write(file, writer -> writer.write("new"), (from, to) -> {
                throw new AtomicMoveNotSupportedException(from.toString(), to.toString(), "Unsupported");
            }));
        assertOriginalOnly(file);
    }

    private void assertOriginalOnly(Path file) throws IOException {
        assertEquals("original", Files.readString(file));
        try (var files = Files.list(directory)) {
            assertEquals(1, files.count());
        }
    }
}
