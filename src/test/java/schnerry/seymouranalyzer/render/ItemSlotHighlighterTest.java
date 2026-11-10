package schnerry.seymouranalyzer.render;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.analyzer.ColorAnalyzer.ColorMatch;
import schnerry.seymouranalyzer.config.MatchPriority;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ItemSlotHighlighterTest {
    @Test
    void exactSunflowerUsesFadeColorEvenWithNormalTierTwoFirst() {
        var colors = Map.of(MatchPriority.NORMAL_T2, 0x78FF8800, MatchPriority.FADE_T0, 0x780000FF);
        assertEquals(0x780000FF, ItemSlotHighlighter.chooseHighlightColor(colors,
            List.of(MatchPriority.NORMAL_T2, MatchPriority.FADE_T0), exact(false, true)));
    }

    @Test
    void searchRemainsVisibleEvenWhenConfiguredBelowAnExactMatch() {
        var colors = Map.of(MatchPriority.SEARCH, 123, MatchPriority.FADE_T0, 456);
        assertEquals(123, ItemSlotHighlighter.chooseHighlightColor(colors,
            List.of(MatchPriority.FADE_T0, MatchPriority.SEARCH), exact(false, true)));
    }

    @Test
    void exactNormalAndCustomMatchesAlsoOverrideOtherMarkings() {
        var colors = Map.of(MatchPriority.NORMAL_T0, 1, MatchPriority.CUSTOM_T1, 2,
            MatchPriority.WORD, 3, MatchPriority.PATTERN, 4, MatchPriority.DUPE, 5);
        var order = List.of(MatchPriority.WORD, MatchPriority.PATTERN, MatchPriority.DUPE,
            MatchPriority.CUSTOM_T1, MatchPriority.NORMAL_T0);
        assertEquals(1, ItemSlotHighlighter.chooseHighlightColor(colors, order, exact(false, false)));
        assertEquals(2, ItemSlotHighlighter.chooseHighlightColor(colors, order, exact(true, false)));
    }

    @Test
    void nearMatchesKeepTheirConfiguredPriorityEvenWhenRoundedDeltaIsZero() {
        var colors = Map.of(MatchPriority.NORMAL_T2, 1, MatchPriority.FADE_T0, 2);
        var near = new ColorMatch("Near", "F58326", 0.00001, 1, 0, false, true, false);
        assertEquals(1, ItemSlotHighlighter.chooseHighlightColor(colors,
            List.of(MatchPriority.NORMAL_T2, MatchPriority.FADE_T0), near));
    }

    @Test
    void noColorMatchKeepsExistingHighlightSelection() {
        assertEquals(3, ItemSlotHighlighter.chooseHighlightColor(Map.of(MatchPriority.WORD, 3),
            List.of(MatchPriority.WORD), null));
        assertNull(ItemSlotHighlighter.chooseHighlightColor(Map.of(), List.of(), null));
    }

    private static ColorMatch exact(boolean custom, boolean fade) {
        return new ColorMatch("Exact", "F58325", 0, 0, 0, custom, fade, false);
    }
}
