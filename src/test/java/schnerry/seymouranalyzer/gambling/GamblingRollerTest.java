package schnerry.seymouranalyzer.gambling;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.config.ClothConfig;
import schnerry.seymouranalyzer.data.ColorDatabase;
import schnerry.seymouranalyzer.util.ColorMath;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import schnerry.seymouranalyzer.config.MatchPriority;
import schnerry.seymouranalyzer.gambling.GamblingRoller.MatchCandidate;

import static org.junit.jupiter.api.Assertions.*;

class GamblingRollerTest {
    @Test
    void normalTierThreeWinsEvenWhenTheFadeIsCloser() {
        MatchCandidate normal = candidate(9.0, false);
        MatchCandidate fade = candidate(5.1, true);

        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true, priority -> 0));
    }

    @Test
    void hiddenHighFadesCannotBecomeTheSelectedMatch() {
        MatchCandidate normal = candidate(9.0, false);

        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, candidate(5.1, true), false, priority -> 0));
        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, candidate(2.1, true), false, priority -> 0));
        assertNull(GamblingRoller.chooseBestCandidate("FFFEFF", null, candidate(5.1, true), false, priority -> 0));
    }

    @Test
    void visibleFadeTierTwoStillFollowsConfiguredPriorities() {
        MatchCandidate normal = candidate(4.0, false);
        MatchCandidate fade = candidate(3.0, true);

        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true,
            priority -> priority == MatchPriority.NORMAL_T2 ? 0 : 1));
        assertSame(fade, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true,
            priority -> priority == MatchPriority.FADE_T2 ? 0 : 1));
    }

    @Test
    void fadeTierOneRemainsAvailableWithHighFadesHidden() {
        MatchCandidate fade = candidate(2.0, true);

        assertSame(fade, GamblingRoller.chooseBestCandidate("FFFEFF", candidate(8.0, false), fade, false, priority -> 0));
    }

    @Test
    void fadeTierTwoStillBeatsNormalTierThreeWhenEnabled() {
        MatchCandidate fade = candidate(4.9, true);

        assertSame(fade, GamblingRoller.chooseBestCandidate("FFFEFF", candidate(8.0, false), fade, true, priority -> 0));
    }

    @Test
    void fadeListFilteringRespectsTheSameBoundaryAsSelection() {
        assertTrue(GamblingRoller.isFadeMatchVisible(2.0, false));
        assertFalse(GamblingRoller.isFadeMatchVisible(2.0001, false));
        assertFalse(GamblingRoller.isFadeMatchVisible(6.0, false));
        assertTrue(GamblingRoller.isFadeMatchVisible(6.0, true));
    }

    @Test
    void exactFadeWinsOverApproximateNormalRegardlessOfPriority() {
        var normal = new MatchCandidate("Pure White", "FFFFFF", 0.666948, false);
        var fade = new MatchCandidate("Snowflake - Stage 13", "FFFEFF", 0.0, true);
        assertSame(fade, GamblingRoller.chooseBestCandidate("#fffeff", normal, fade, false,
            priority -> priority == MatchPriority.NORMAL_T0 ? 0 : 1));
    }

    @Test
    void exactNormalWinsOverApproximateFadeRegardlessOfPriority() {
        var normal = new MatchCandidate("Normal", "FFFEFF", 0.0, false);
        var fade = new MatchCandidate("Fade", "FFFFFF", 0.666948, true);
        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true,
            priority -> priority == MatchPriority.FADE_T0 ? 0 : 1));
    }

    @Test
    void fuzzyZeroDoesNotCountAsAnExactTarget() {
        var normal = new MatchCandidate("Normal", "FFFFFF", 0.001, false);
        var fade = new MatchCandidate("Fade", "FFFEFF", 0.0, true);
        assertSame(fade, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true,
            priority -> priority == MatchPriority.NORMAL_T0 ? 0 : 1));
    }

    @Test
    void exactTiesStillFollowConfiguredPriority() {
        var normal = new MatchCandidate("Normal", "FFFEFF", 0.0, false);
        var fade = new MatchCandidate("Fade", "FFFEFF", 0.0, true);
        assertSame(fade, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true,
            priority -> priority == MatchPriority.FADE_T0 ? 0 : 1));
        assertSame(normal, GamblingRoller.chooseBestCandidate("FFFEFF", normal, fade, true, priority -> 0));
    }

    @Test
    void bundledExactAndPrioritizedRollsKeepSelectedScoresSeparateFromRawTopThree(@TempDir Path tempDir)
        throws Exception {
        var databaseConstructor = ColorDatabase.class.getDeclaredConstructor();
        databaseConstructor.setAccessible(true);
        var database = databaseConstructor.newInstance();
        var configConstructor = ClothConfig.class.getDeclaredConstructor(File.class);
        configConstructor.setAccessible(true);
        var config = configConstructor.newInstance(tempDir.toFile());
        Collections.swap(config.getMatchPriorities(), 0,
            config.getMatchPriorities().indexOf(MatchPriority.NORMAL_T0));

        var exact = GamblingRoller.classifyColor(0xFFFEFF, true, database, config);
        assertEquals("Snowflake - Stage 13", exact.closestName());
        assertEquals("FFFEFF", exact.selectedMatch().matchHex());
        assertEquals(0.0, exact.selectedMatch().deltaE());
        assertEquals(GamblingRoller.Tier.FADE_T0, exact.tier());

        replaceColors(database, "targetColors", Map.of("Normal", "FFFFFF"));
        replaceColors(database, "fadeDyes", Map.of("Fade", "FEFEFF"));
        var prioritized = GamblingRoller.classifyColor(0xFFFEFF, true, database, config);
        assertEquals("Normal", prioritized.closestName());
        assertEquals("FFFFFF", prioritized.selectedMatch().matchHex());
        assertEquals(ColorMath.calculateDeltaE("FFFEFF", "FFFFFF"), prioritized.selectedMatch().deltaE());
        assertEquals(GamblingRoller.Tier.T0, prioritized.tier());
        assertEquals("Fade", prioritized.topMatches().getFirst().name());
    }

    @SuppressWarnings("unchecked")
    private static void replaceColors(ColorDatabase database, String fieldName, Map<String, String> values)
        throws Exception {
        var field = ColorDatabase.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        var colors = (Map<String, String>) field.get(database);
        colors.clear();
        colors.putAll(values);
    }

    private static MatchCandidate candidate(double deltaE, boolean fade) {
        return new MatchCandidate(fade ? "Fade" : "Normal", "FFFFFF", deltaE, fade);
    }
}
