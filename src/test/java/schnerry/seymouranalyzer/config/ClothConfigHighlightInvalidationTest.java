package schnerry.seymouranalyzer.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.render.ItemSlotHighlighter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class ClothConfigHighlightInvalidationTest {
    @TempDir
    Path directory;

    @Test
    void relevantSettingsAndDataInvalidateWithoutConstructingRenderer() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        var instance = ItemSlotHighlighter.class.getDeclaredField("instance");
        instance.setAccessible(true);
        Object renderer = instance.get(null);

        assertInvalidates(() -> { config.setWordsEnabled(false); config.save(); });
        assertInvalidates(() -> { config.setPatternsEnabled(false); config.save(); });
        assertInvalidates(() -> { config.setDupesEnabled(false); config.save(); });
        assertInvalidates(() -> { config.setFadeDyesEnabled(false); config.save(); });
        assertInvalidates(() -> { config.setCustomColorsEnabled(false); config.save(); });
        assertInvalidates(() -> { config.setPieceSpecificEnabled(true); config.save(); });
        assertInvalidates(() -> { config.getWordList().put("BEEF", "00BEEF"); config.saveData(); });
        assertInvalidates(() -> { config.getCustomColors().put("Custom", "ABCDEF"); config.saveData(); });
        assertInvalidates(() -> config.setHighlightColor(MatchPriority.WORD, 0x11223344));
        assertInvalidates(() -> config.resetHighlightColor(MatchPriority.WORD));
        var priorities = new ArrayList<>(config.getMatchPriorities());
        Collections.swap(priorities, 0, 1);
        assertInvalidates(() -> config.setMatchPriorities(priorities));
        assertEquals(renderer, instance.get(null));
    }

    @Test
    void positionTooltipAndProfileOnlySavesKeepHighlightsCached() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        long before = revision();
        config.setInfoBoxX(123);
        config.setInfoBoxY(456);
        config.setInfoBoxScale(1.5f);
        config.setColoredHexText(false);
        config.setHideLeadingTooltipZeros(true);
        config.setDbCompareMode(DBCompareMode.UNIQUE);
        assertTrue(config.save());
        config.putProfile("profile", "Apple");
        config.setCustomProfileName("profile", "Main");
        config.clearCustomProfileName("profile");
        assertTrue(config.saveData());
        config.load();
        assertEquals(before, revision());
    }

    @Test
    void reloadAndFailedSaveStillInvalidateChangedMemory() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        Files.writeString(directory.resolve("config.json"), "{\"wordsEnabled\":false}");
        assertInvalidates(config::load);
        Files.writeString(directory.resolve("config.json"), "{broken");
        config.load();
        assertInvalidates(() -> {
            config.setWordsEnabled(true);
            assertFalse(config.save());
        });
        Files.writeString(directory.resolve("data.json"), "{broken");
        config.load();
        assertInvalidates(() -> {
            config.getWordList().put("BEEF", "00BEEF");
            assertFalse(config.saveData());
        });
    }

    private static void assertInvalidates(Runnable action) throws Exception {
        long before = revision();
        action.run();
        assertTrue(revision() > before);
    }

    private static long revision() throws Exception {
        var field = ItemSlotHighlighter.class.getDeclaredField("cacheRevision");
        field.setAccessible(true);
        return ((AtomicLong) field.get(null)).get();
    }
}
