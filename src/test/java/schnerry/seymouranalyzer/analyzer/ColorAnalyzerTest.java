package schnerry.seymouranalyzer.analyzer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.config.ClothConfig;
import schnerry.seymouranalyzer.config.MatchPriority;
import schnerry.seymouranalyzer.data.ColorDatabase;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ColorAnalyzerTest {
    @TempDir Path tempDir;
    private ColorDatabase database;
    private ClothConfig config;
    private ColorAnalyzer analyzer;

    @BeforeEach
    void setUp() throws Exception {
        var databaseConstructor = ColorDatabase.class.getDeclaredConstructor();
        databaseConstructor.setAccessible(true);
        database = databaseConstructor.newInstance();
        var configConstructor = ClothConfig.class.getDeclaredConstructor(File.class);
        configConstructor.setAccessible(true);
        config = configConstructor.newInstance(tempDir.toFile());
        config.getCustomColors().clear();
        config.setPieceSpecificEnabled(true);
        analyzer = new ColorAnalyzer(database, config);
    }

    @Test
    void exactSunflowerRemainsTopMatchWithNormalTierTwoFirst() {
        prioritize(MatchPriority.NORMAL_T2);
        var result = analyzer.analyzeArmorColor("F58325", "Cashmere Jacket");
        assertEquals("Sunflower - Stage 19", result.bestMatch().name());
        assertEquals(0, result.bestMatch().absoluteDistance());
        assertTrue(result.bestMatch().isFade());
    }

    @Test
    void bundledSnowflakeExactMatchSurvivesNearNormalGuardOnEverySlot() {
        assertEquals("FFFEFF", database.getFadeDyes().get("Snowflake - Stage 13"));
        config.setShowHighFades(false);
        for (String piece : List.of("Velvet Top Hat", "Cashmere Jacket", "Satin Trousers", "Oxford Shoes")) {
            var result = analyzer.analyzeArmorColor("#fffeff", piece);
            assertEquals("Snowflake - Stage 13", result.bestMatch().name(), piece);
            assertEquals(0.0, result.bestMatch().deltaE());
            assertEquals(0, result.bestMatch().absoluteDistance());
            assertEquals(0, result.tier());
        }
    }

    @Test
    void exactNormalWinsOverApproximateFadeWithFadeFirstPriority() throws Exception {
        colors("targetColors", Map.of("Normal", "FFFEFF"));
        colors("fadeDyes", Map.of("Fade - Stage 1", "FFFFFF"));
        prioritize(MatchPriority.FADE_T0);
        assertEquals("Normal", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
    }

    @Test
    void exactCustomWinsOverApproximateNormalAndFade() throws Exception {
        colors("targetColors", Map.of("Normal", "FFFFFF"));
        colors("fadeDyes", Map.of("Fade - Stage 1", "FFFFFF"));
        config.getCustomColors().put("Custom", "FFFEFF");
        prioritize(MatchPriority.FADE_T0);
        assertEquals("Custom", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
        config.setCustomColorsEnabled(false);
        assertNotEquals("Custom", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
    }

    @Test
    void disabledFadesAndInvalidSlotsStillExcludeExactMatches() throws Exception {
        config.setFadeDyesEnabled(false);
        assertFalse(analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().isFade());
        colors("targetColors", Map.of("Normal", "FFFFFF", "Boots", "FFFEFF"));
        assertEquals("Normal", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
        assertEquals("Boots", analyzer.analyzeArmorColor("FFFEFF", "boots").bestMatch().name());
    }

    @Test
    void exactTiesKeepExistingCategoryOrder() throws Exception {
        colors("targetColors", Map.of("Normal", "FFFEFF"));
        colors("fadeDyes", Map.of("Fade - Stage 1", "FFFEFF"));
        config.getCustomColors().put("Custom", "FFFEFF");
        prioritize(MatchPriority.FADE_T0);
        assertEquals(List.of("Custom", "Normal", "Fade - Stage 1"),
            analyzer.analyzeArmorColor("FFFEFF", "helmet").top3Matches().stream()
                .map(ColorAnalyzer.ColorMatch::name).toList());
    }

    @Test
    void nonExactCustomPriorityRemainsConfigurable() throws Exception {
        colors("targetColors", Map.of("Normal", "FFFFFF"));
        colors("fadeDyes", Map.of());
        config.getCustomColors().put("Custom", "FFFDFF");
        prioritize(MatchPriority.CUSTOM_T1);
        assertEquals("Custom", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
        prioritize(MatchPriority.NORMAL_T0);
        assertEquals("Normal", analyzer.analyzeArmorColor("FFFEFF", "helmet").bestMatch().name());
    }

    private void prioritize(MatchPriority first) {
        Collections.swap(config.getMatchPriorities(), 0, config.getMatchPriorities().indexOf(first));
    }

    @SuppressWarnings("unchecked")
    private void colors(String fieldName, Map<String, String> values) throws Exception {
        var field = ColorDatabase.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        var colors = (Map<String, String>) field.get(database);
        colors.clear();
        colors.putAll(values);
    }
}
