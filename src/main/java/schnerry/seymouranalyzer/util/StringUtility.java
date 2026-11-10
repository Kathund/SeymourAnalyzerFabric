package schnerry.seymouranalyzer.util;

import java.util.regex.Pattern;
import java.util.HashMap;
import java.util.Map;

public class StringUtility {
    private static final Pattern FORMATTING_PATTERN = Pattern.compile("§[0-9A-FK-OR]", Pattern.CASE_INSENSITIVE);

    public static boolean isSeymourArmor(String itemName) {
        String cleanName = removeFormatting(itemName);

        return cleanName.contains("Velvet Top Hat") ||
            cleanName.contains("Cashmere Jacket") ||
            cleanName.contains("Satin Trousers") ||
            cleanName.contains("Oxford Shoes");
    }

    public static String removeFormatting(String text) {
        return FORMATTING_PATTERN.matcher(text).replaceAll("");
    }

    // Callers retain their own case, hash and whitespace normalization.
    public static Pattern compileHexSearchPattern(String search) {
        if (search.length() != 6 || !search.matches("[0-9A-FWXYZ]+")) return null;
        StringBuilder regex = new StringBuilder("^");
        Map<Character, Integer> groups = new HashMap<>();
        for (char character : search.toCharArray()) {
            if (character == 'X') regex.append("[0-9A-F]");
            else if (character == 'W' || character == 'Y' || character == 'Z') {
                Integer group = groups.get(character);
                if (group == null) {
                    groups.put(character, groups.size() + 1);
                    regex.append("([0-9A-F])");
                } else regex.append("\\").append(group);
            } else regex.append(character);
        }
        return Pattern.compile(regex.append("$").toString());
    }

    // Word/workbook patterns slide over the input; bindings reset for each attempt.
    public static boolean containsWordPattern(String hex, String pattern) {
        if (!pattern.contains("W") && !pattern.contains("Y") && !pattern.contains("Z") && !pattern.contains("X")) {
            return hex.contains(pattern);
        }
        for (int start = 0; start + pattern.length() <= hex.length(); start++) {
            if (matchesWordAt(hex, start, pattern)) return true;
        }
        return false;
    }

    private static boolean matchesWordAt(String hex, int start, String pattern) {
        char wBound = 0, yBound = 0, zBound = 0;
        boolean wSeen = false, ySeen = false, zSeen = false;
        for (int i = 0; i < pattern.length(); i++) {
            char p = pattern.charAt(i);
            char h = hex.charAt(start + i);
            switch (p) {
                case 'X': break;
                case 'W':
                    if (!wSeen) { wBound = h; wSeen = true; }
                    else if (h != wBound) return false;
                    break;
                case 'Y':
                    if (!ySeen) { yBound = h; ySeen = true; }
                    else if (h != yBound) return false;
                    break;
                case 'Z':
                    if (!zSeen) { zBound = h; zSeen = true; }
                    else if (h != zBound) return false;
                    break;
                default:
                    if (h != p) return false;
            }
        }
        return true;
    }
}
