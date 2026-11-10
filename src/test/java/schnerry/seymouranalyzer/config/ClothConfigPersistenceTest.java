package schnerry.seymouranalyzer.config;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ClothConfigPersistenceTest {
    @TempDir
    Path directory;

    @Test
    void createsMissingFilesAndRoundTripsUserData() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        config.setInfoBoxEnabled(false);
        config.setInfoBoxX(123);
        config.setInfoBoxScale(1.25f);
        config.getCustomColors().put("Custom", "ABCDEF");
        config.getWordList().put("BEEF", "00BEEF");
        config.putProfile("profile-a", "Apple");
        config.setCustomProfileName("profile-a", "Main");

        assertTrue(config.save());
        assertTrue(config.saveData());

        ClothConfig restored = new ClothConfig(directory.toFile());
        assertFalse(restored.isInfoBoxEnabled());
        assertEquals(123, restored.getInfoBoxX());
        assertEquals(1.25f, restored.getInfoBoxScale());
        assertEquals(Map.of("Custom", "ABCDEF"), restored.getCustomColors());
        assertEquals(Map.of("BEEF", "00BEEF"), restored.getWordList());
        assertEquals(Map.of("profile-a", "Apple"), restored.getProfiles());
        assertEquals(Map.of("profile-a", "Main"), restored.getCustomProfileNames());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{broken", "{\"infoBoxEnabled\":null}",
        "{\"infoBoxEnabled\":\"false\"}", "{\"infoBoxX\":1.5}",
        "{\"matchPriorities\":[null]}", "{\"highlightColors\":{\"WORD\":\"bad-hex\"}}"})
    void failedSettingsLoadPreservesSourceAndLeavesDataWritable(String source) throws Exception {
        Path file = directory.resolve("config.json");
        Files.writeString(file, source);
        ClothConfig config = new ClothConfig(directory.toFile());
        config.setInfoBoxEnabled(false);

        assertFalse(config.save());
        assertEquals(source, Files.readString(file));
        config.putProfile("profile-a", "Apple");
        assertEquals("Apple", JsonParser.parseString(Files.readString(directory.resolve("data.json")))
            .getAsJsonObject().getAsJsonObject("profiles").get("profile-a").getAsString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{broken", "{\"customColors\":null}",
        "{\"profiles\":{\"profile-a\":null}}", "{\"wordList\":{\"word\":7}}"})
    void failedDataLoadBlocksAutomaticProfileSaveAndLeavesSettingsWritable(String source) throws Exception {
        Path file = directory.resolve("data.json");
        Files.writeString(file, source);
        ClothConfig config = new ClothConfig(directory.toFile());

        config.putProfile("profile-a", "Apple");
        config.setCustomProfileName("profile-a", "Main");
        assertFalse(config.saveData());
        assertEquals(source, Files.readString(file));
        assertTrue(config.save());
    }

    @Test
    void invalidLaterEntriesDoNotPublishPartialSettingsOrData() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        config.getCustomColors().put("Kept", "123456");
        config.getWordList().put("Kept word", "ABCDEF");
        Files.writeString(directory.resolve("config.json"), """
            {"infoBoxEnabled":false,"infoBoxX":123,"highlightColors":{"WORD":"FF123456","DUPE":null}}
            """);
        Files.writeString(directory.resolve("data.json"), """
            {"customColors":{"New":"ABCDEF"},"wordList":{"New":"123456","Invalid":null}}
            """);

        config.load();

        assertTrue(config.isInfoBoxEnabled());
        assertEquals(50, config.getInfoBoxX());
        assertEquals(MatchPriority.WORD.getDefaultColor(), config.getHighlightColor(MatchPriority.WORD));
        assertEquals(Map.of("Kept", "123456"), config.getCustomColors());
        assertEquals(Map.of("Kept word", "ABCDEF"), config.getWordList());
        assertFalse(config.save());
        assertFalse(config.saveData());
    }

    @Test
    void onlyExplicitSuccessfulReloadReenablesWrites() throws Exception {
        Path settings = directory.resolve("config.json");
        Path data = directory.resolve("data.json");
        Files.writeString(settings, "null");
        Files.writeString(data, "null");
        ClothConfig config = new ClothConfig(directory.toFile());
        Files.writeString(settings, "{\"infoBoxEnabled\":false}");
        Files.writeString(data, "{\"profiles\":{\"profile-a\":\"Apple\"}}");

        assertFalse(config.save());
        assertFalse(config.saveData());
        config.load();

        assertFalse(config.isInfoBoxEnabled());
        assertEquals("Apple", config.getProfiles().get("profile-a"));
        assertTrue(config.save());
        assertTrue(config.saveData());
    }

    @Test
    void validLegacyFieldsPrioritiesAndHighlightsRoundTrip() throws Exception {
        Files.writeString(directory.resolve("config.json"), """
            {"dbCompareMode":"unique","autoPinGui":true,"infoBoxY":-20,
             "matchPriorities":["WORD","SEARCH","FUTURE_PRIORITY"],
             "highlightColors":{"WORD":"FF123456"},"futureSetting":{"anything":true}}
            """);
        ClothConfig config = new ClothConfig(directory.toFile());
        assertTrue(config.isInfoBoxEnabled());
        assertEquals(DBCompareMode.UNIQUE, config.getDbCompareMode());
        assertTrue(config.isAutoPinGui());
        assertEquals(-20, config.getInfoBoxY());
        assertEquals(MatchPriority.WORD, config.getMatchPriorities().getFirst());
        assertEquals(MatchPriority.values().length, config.getMatchPriorities().size());
        assertEquals(0xFF123456, config.getHighlightColor(MatchPriority.WORD));
        assertTrue(config.save());

        ClothConfig restored = new ClothConfig(directory.toFile());
        assertEquals(config.getMatchPriorities(), restored.getMatchPriorities());
        assertEquals(0xFF123456, restored.getHighlightColor(MatchPriority.WORD));
        assertEquals(DBCompareMode.UNIQUE, restored.getDbCompareMode());
    }
}
