package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class ChecklistGenerationConcurrencyTest {
    @TempDir Path directory;

    @Test
    void serializesRequestsAndDiscardsAnOvertakenSnapshotWithoutPublishingMixedCategories() throws Exception {
        CollectionManager manager = new CollectionManager(directory.resolve("collection.json").toFile());
        manager.addPiece(piece("old"), "profile");
        ChecklistCache cache = new ChecklistCache(directory.resolve("checklist.json"));
        assertTrue(cache.publishAll(Map.of(), Map.of(), 0, "previous"));
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> ChecklistCacheGenerator.generateAllCaches(manager, cache,
                (category, current, total) -> {
                    if (current != 1) return;
                    started.countDown();
                    try {
                        if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Fixture timeout");
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        throw new IllegalStateException(exception);
                    }
                }));
            try {
                assertTrue(started.await(10, TimeUnit.SECONDS));
                manager.removePiece("old");
                manager.addPiece(piece("new"), "profile");
                var second = executor.submit(() -> {
                    secondStarted.countDown();
                    return ChecklistCacheGenerator.generateAllCaches(manager, cache, (name, index, total) -> {});
                });
                assertTrue(secondStarted.await(10, TimeUnit.SECONDS));
                assertTrue(cache.isFor("previous"));
                release.countDown();
                assertFalse(first.get(10, TimeUnit.SECONDS));
                assertTrue(second.get(10, TimeUnit.SECONDS));
                assertTrue(cache.isFor(manager.snapshot().fingerprint()));
                assertFalse(manager.checklistNeedsRefresh());
                assertFalse(cache.getNormalColorCache().isEmpty());
                assertFalse(cache.getFadeDyeOptimalCache().isEmpty());
                assertTrue(new ChecklistCache(directory.resolve("checklist.json"))
                    .isFor(manager.snapshot().fingerprint()));
            } finally {
                release.countDown();
            }
        }
    }

    private static ArmorPiece piece(String uuid) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName("Velvet Top Hat");
        piece.setHexcode("FFFEFF");
        return piece;
    }
}
