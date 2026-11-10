package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ChecklistCacheGeneratorTest {
    @TempDir
    Path directory;

    @Test
    void matchingFingerprintMarksCollectionFreshWithoutRecomputingCategories() throws Exception {
        var constructor = CollectionManager.class.getDeclaredConstructor(File.class);
        constructor.setAccessible(true);
        CollectionManager manager = constructor.newInstance(directory.resolve("collection.json").toFile());
        ChecklistCache cache = new ChecklistCache(directory.resolve("checklist.json"));
        assertTrue(cache.publishAll(Map.of(), Map.of(), 0, manager.snapshot().fingerprint()));
        AtomicInteger categoriesComputed = new AtomicInteger();

        assertTrue(ChecklistCacheGenerator.generateAllCaches(manager, cache,
            (category, current, total) -> categoriesComputed.incrementAndGet()));
        assertEquals(0, categoriesComputed.get());
        assertFalse(manager.checklistNeedsRefresh());
    }

    @Test
    void asynchronousRequestDuringCooldownDoesNotQueueGeneration() throws Exception {
        var deadline = ChecklistCacheGenerator.class.getDeclaredField("nextGenerationRequest");
        deadline.setAccessible(true);
        var requested = ChecklistCacheGenerator.class.getDeclaredField("generationRequested");
        requested.setAccessible(true);
        AtomicBoolean running = (AtomicBoolean) requested.get(null);
        long previousDeadline = deadline.getLong(null);
        long futureDeadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        assertFalse(running.get());
        try {
            deadline.setLong(null, futureDeadline);
            ChecklistCacheGenerator.requestGeneration();
            assertFalse(running.get());
            assertEquals(futureDeadline, deadline.getLong(null));
        } finally {
            deadline.setLong(null, previousDeadline);
        }
    }

}
