package schnerry.seymouranalyzer.util;

import java.io.IOException;
import java.io.Writer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

public final class AtomicFiles {
    private AtomicFiles() {}

    @FunctionalInterface
    public interface WriterAction {
        void write(Writer writer) throws IOException;
    }

    @FunctionalInterface
    interface MoveAction {
        void move(Path source, Path target) throws IOException;
    }

    public static void write(Path target, WriterAction action) throws IOException {
        write(target, action, (source, destination) -> Files.move(source, destination,
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING));
    }

    static void write(Path target, WriterAction action, MoveAction move) throws IOException {
        Path destination = target.toAbsolutePath();
        if (Files.isSymbolicLink(destination)) destination = destination.toRealPath();
        if (Files.isDirectory(destination)) throw new IOException("Save target is a directory: " + destination);
        Files.createDirectories(destination.getParent());
        Path temporary = Files.createTempFile(destination.getParent(), destination.getFileName() + ".", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                action.write(writer);
            }
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            // Never fall back to a replacement that could truncate the previous file.
            move.move(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
