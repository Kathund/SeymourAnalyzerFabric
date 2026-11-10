package schnerry.seymouranalyzer.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TooltipHexFormatterTest {
    @Test
    void shortensOnlyLeadingZerosAndPreservesTheColorValue() {
        for (String hex : new String[]{"001111", "000001", "000000", "010010", "ABCDEF"}) {
            String shortened = TooltipHexFormatter.format(hex, true);
            assertEquals(Integer.parseInt(hex, 16), Integer.parseInt(shortened, 16));
            assertEquals(hex, TooltipHexFormatter.format(shortened, false));
            assertEquals(hex, TooltipHexFormatter.format(hex, false));
        }
        assertEquals("1111", TooltipHexFormatter.format("001111", true));
        assertEquals("10010", TooltipHexFormatter.format("010010", true));
        assertEquals("0", TooltipHexFormatter.format("000000", true));
    }

    @Test
    void restoresCachedTooltipTextAfterTheSettingIsDisabled() {
        String original = "Hex: #001111 [DYED - Original: #00000A]";
        String shortened = TooltipHexFormatter.formatHexesInText(original, true);

        assertEquals("Hex: #1111 [DYED - Original: #A]", shortened);
        assertEquals("1111", TooltipHexFormatter.readHexLine(shortened));
        assertEquals(0x001111, Integer.parseInt(TooltipHexFormatter.readHexLine(shortened), 16));
        assertEquals(original, TooltipHexFormatter.formatHexesInText(shortened, false));
    }

    @Test
    void handlesShortBlackHexWithoutReadingIntoTheDyedWarning() {
        String text = "Hex: #0 [DYED - Original: #123456]";
        assertEquals("0", TooltipHexFormatter.readHexLine(text));
        assertEquals("Hex: #000000 [DYED - Original: #123456]",
            TooltipHexFormatter.formatHexesInText(text, false));
    }

    @Test
    void rejectsMalformedHexLinesInsteadOfRecoloringFromAnotherToken() {
        assertNull(TooltipHexFormatter.readHexLine("Hex: #001111F [DYED - Original: #123456]"));
        assertNull(TooltipHexFormatter.readHexLine("Hex: #"));
        assertNull(TooltipHexFormatter.readHexLine("Hex: #XYZ123"));
        assertNull(TooltipHexFormatter.readHexLine("Closest: #001111"));
    }
}
