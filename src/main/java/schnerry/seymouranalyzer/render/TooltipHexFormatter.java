package schnerry.seymouranalyzer.render;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class TooltipHexFormatter {
    private static final Pattern HEX_LINE = Pattern.compile("^Hex: #([0-9A-Fa-f]{1,6})(?=\\s|$)");
    private static final Pattern HEX_TOKEN = Pattern.compile("#([0-9A-Fa-f]{1,6})(?![0-9A-Fa-f])");

    private TooltipHexFormatter() {}

    public static String format(String hex, boolean hideLeadingZeros) {
        if (hex == null) return null;
        if (!hideLeadingZeros) return "0".repeat(Math.max(0, 6 - hex.length())) + hex;
        int first = 0;
        while (first < hex.length() - 1 && hex.charAt(first) == '0') first++;
        return hex.substring(first);
    }

    public static String readHexLine(String text) {
        Matcher matcher = HEX_LINE.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    public static String formatHexesInText(String text, boolean hideLeadingZeros) {
        return HEX_TOKEN.matcher(text).replaceAll(match -> "#" + format(match.group(1), hideLeadingZeros));
    }
}
