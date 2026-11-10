package schnerry.seymouranalyzer.util;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class StringUtilityPatternTest {
    @Test
    void hexSearchIsAnchoredAndKeepsEachBoundWildcardIndependent() {
        assertTrue(StringUtility.compileHexSearchPattern("WWYYZZ").matcher("112233").matches());
        assertTrue(StringUtility.compileHexSearchPattern("WWYYZZ").matcher("111111").matches());
        assertFalse(StringUtility.compileHexSearchPattern("WWYYZZ").matcher("121133").matches());
        assertTrue(StringUtility.compileHexSearchPattern("WXWYXZ").matcher("A1AA2A").matches());
        assertFalse(StringUtility.compileHexSearchPattern("WXWYXZ").matcher("A1BA2A").matches());
        assertTrue(StringUtility.compileHexSearchPattern("ABCDEF").matcher("ABCDEF").matches());
        assertFalse(StringUtility.compileHexSearchPattern("XXXXXX").matcher("G12345").matches());
        assertFalse(StringUtility.compileHexSearchPattern("XXXXXX").matcher("0123456").matches());
    }

    @Test
    void hexCompilerLeavesNormalizationAndOrdinaryTextFallbackToCallers() {
        for (String text : List.of("", "ABC", "XXXXXXX", "boots", "abcdef", "#ABCDEF", " ABCDEF", "ABCDEF ")) {
            assertNull(StringUtility.compileHexSearchPattern(text), text);
        }
        String rawWeightSearch = " #aXwWyz ";
        assertNull(StringUtility.compileHexSearchPattern(rawWeightSearch.toUpperCase()));
        assertTrue(StringUtility.compileHexSearchPattern(rawWeightSearch.trim().toUpperCase().replace("#", ""))
            .matcher("ABCCDD").matches());
    }

    @Test
    void wordPatternsSlideAndResetBindingsForEachWindow() {
        assertTrue(StringUtility.containsWordPattern("0122AB", "WW"));
        assertTrue(StringUtility.containsWordPattern("0123AB", "23A"));
        assertTrue(StringUtility.containsWordPattern("011111", "WWYY"));
        assertTrue(StringUtility.containsWordPattern("000000", "WWYYZZ"));
        assertFalse(StringUtility.containsWordPattern("123456", "WW"));
        assertFalse(StringUtility.containsWordPattern("012345", "XXXXXXX"));
        assertTrue(StringUtility.containsWordPattern("012345", ""));
        assertTrue(StringUtility.containsWordPattern("", ""));
        assertFalse(StringUtility.containsWordPattern("012345", "abc"));
        assertTrue(StringUtility.containsWordPattern("G!", "XX"));
    }

    @Test
    void sharedWordMatchingPreservesWorkbookReferenceBehavior() {
        Random random = new Random(10);
        String alphabet = "01ABWXYZ";
        for (int sample = 0; sample < 500; sample++) {
            StringBuilder hex = new StringBuilder();
            StringBuilder pattern = new StringBuilder();
            for (int i = 0; i < 6; i++) hex.append("01AB".charAt(random.nextInt(4)));
            int length = random.nextInt(8);
            for (int i = 0; i < length; i++) pattern.append(alphabet.charAt(random.nextInt(alphabet.length())));
            assertEquals(workbookReference(hex.toString(), pattern.toString()),
                StringUtility.containsWordPattern(hex.toString(), pattern.toString()), hex + " / " + pattern);
            if (length == 6) {
                assertEquals(workbookReference(hex.toString(), pattern.toString()),
                    StringUtility.compileHexSearchPattern(pattern.toString()).matcher(hex).matches());
            }
        }
    }

    private static boolean workbookReference(String hex, String pattern) {
        for (int start = 0; start + pattern.length() <= hex.length(); start++) {
            Map<Character, Character> bound = new HashMap<>();
            boolean good = true;
            for (int i = 0; i < pattern.length(); i++) {
                char p = pattern.charAt(i), h = hex.charAt(start + i);
                if (p == 'X') continue;
                if (p == 'W' || p == 'Y' || p == 'Z') {
                    if (bound.putIfAbsent(p, h) != null && bound.get(p) != h) good = false;
                } else if (p != h) good = false;
            }
            if (good) return true;
        }
        return false;
    }
}
