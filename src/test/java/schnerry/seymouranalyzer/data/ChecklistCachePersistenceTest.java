package schnerry.seymouranalyzer.data;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChecklistCachePersistenceTest {
    @TempDir
    Path directory;

    @Test
    void ignoresOldAssignmentsWithoutRewritingTheirSource() throws Exception {
        Path file = directory.resolve("checklist.json");
        String oldCache = """
            {"cacheVersion":%d,"collectionSize":42,
             "normalColorCache":{"Normal":{"category":"Normal","matchesByIndex":{}}},
             "fadeDyeOptimalCache":{"Fade":{"category":"Fade","matchesByIndex":{}}}}
            """.formatted(DataVersions.CHECKLIST_CACHE - 1);
        Files.writeString(file, oldCache);

        ChecklistCache cache = new ChecklistCache(file);
        assertEquals(0, cache.getCollectionSize());
        assertTrue(cache.getNormalColorCache().isEmpty());
        assertTrue(cache.getFadeDyeOptimalCache().isEmpty());
        assertEquals(oldCache, Files.readString(file));
    }

    @Test
    void roundTripsAssignmentsWithCurrentAlgorithmVersion() throws Exception {
        Path file = directory.resolve("checklist.json");
        ChecklistCache cache = new ChecklistCache(file);
        ChecklistCache.CategoryCache category = new ChecklistCache.CategoryCache();
        category.category = "Snowflake";
        ChecklistCache.StageMatches stage = new ChecklistCache.StageMatches();
        stage.stageHex = "FFFEFF";
        stage.calculated = true;
        stage.helmet = new ChecklistCache.MatchInfo("Velvet Top Hat", "FFFEFF", 0, "uuid-1");
        category.matchesByIndex.put(12, stage);
        assertTrue(cache.publishAll(Map.of(), Map.of("Snowflake", category), 1, "snapshot-a"));

        assertEquals(DataVersions.CHECKLIST_CACHE, JsonParser.parseString(Files.readString(file))
            .getAsJsonObject().get("cacheVersion").getAsInt());
        ChecklistCache restored = new ChecklistCache(file);
        assertEquals(1, restored.getCollectionSize());
        assertTrue(restored.isFor("snapshot-a"));
        assertFalse(restored.isFor("snapshot-b"));
        ChecklistCache.MatchInfo helmet = restored.getFadeDyeOptimalCache("Snowflake").matchesByIndex.get(12).helmet;
        assertEquals("uuid-1", helmet.uuid);
        assertEquals("FFFEFF", helmet.hex);
        assertEquals(0, helmet.deltaE);
    }

    @Test
    void failedPublicationKeepsBothOldMapsAndFingerprintAndCanRetry() throws Exception {
        Path file = directory.resolve("checklist.json");
        ChecklistCache cache = new ChecklistCache(file);
        ChecklistCache.CategoryCache oldNormal = new ChecklistCache.CategoryCache();
        oldNormal.category = "Old normal";
        ChecklistCache.CategoryCache oldFade = new ChecklistCache.CategoryCache();
        oldFade.category = "Old fade";
        assertTrue(cache.publishAll(Map.of("Normal", oldNormal), Map.of("Fade", oldFade), 1, "old"));
        String original = Files.readString(file);
        Path backup = directory.resolve("previous.json");
        Files.move(file, backup);
        Files.createDirectory(file);

        ChecklistCache.CategoryCache replacement = new ChecklistCache.CategoryCache();
        replacement.category = "New";
        assertFalse(cache.publishAll(Map.of("New", replacement), Map.of(), 2, "new"));
        assertTrue(cache.isFor("old"));
        assertSame(oldNormal, cache.getNormalColorCache("Normal"));
        assertSame(oldFade, cache.getFadeDyeOptimalCache("Fade"));
        assertEquals(1, cache.getCollectionSize());
        assertEquals(original, Files.readString(backup));

        Files.delete(file);
        Files.move(backup, file);
        assertTrue(cache.publishAll(Map.of("New", replacement), Map.of(), 2, "new"));
        assertTrue(cache.isFor("new"));
        assertNull(cache.getNormalColorCache("Normal"));
        assertTrue(cache.getFadeDyeOptimalCache().isEmpty());
        ChecklistCache restored = new ChecklistCache(file);
        assertTrue(restored.isFor("new"));
        assertEquals("New", restored.getNormalColorCache("New").category);
        assertEquals(2, restored.getCollectionSize());
    }

    @Test
    void malformedCurrentCacheDoesNotExposePartialCategories() throws Exception {
        Path file = directory.resolve("checklist.json");
        Files.writeString(file, """
            {"cacheVersion":%d,"fingerprint":"current","collectionSize":1,"lastUpdated":1,
             "normalColorCache":{"Normal":{"category":"Normal","matchesByIndex":{}}},
             "fadeDyeOptimalCache":[]}
            """.formatted(DataVersions.CHECKLIST_CACHE));
        ChecklistCache cache = new ChecklistCache(file);
        assertFalse(cache.isFor("current"));
        assertTrue(cache.getNormalColorCache().isEmpty());
        assertTrue(cache.getFadeDyeOptimalCache().isEmpty());
    }

}
