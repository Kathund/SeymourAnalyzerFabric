package schnerry.seymouranalyzer.data;

import lombok.Getter;
import lombok.Setter;
import schnerry.seymouranalyzer.analyzer.ColorAnalyzer;

import java.util.List;

/**
 * Represents a scanned armor piece with color analysis
 */
@Getter
@Setter
public class ArmorPiece {
    private String uuid;
    private String pieceName;
    private String hexcode;
    private ChestLocation chestLocation;
    private BestMatch bestMatch;
    private List<ColorMatch> allMatches;
    private String wordMatch;
    private String specialPattern;
    private long timestamp; // Hypixel Skyblock timestamp
    private String profileId;

    public boolean isProfileUnassigned() {
        return profileId == null || profileId.isBlank();
    }

    // Transient fields for hex search (not serialized)
    private transient String cachedSearchHex;
    private transient Double cachedSearchDeltaE;
    private transient Integer cachedSearchDistance;

    public static class ChestLocation {
        public int x, y, z;

        public ChestLocation(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public String toString() {
            return x + ", " + y + ", " + z;
        }
    }

    public static class BestMatch {
        public String colorName;
        public String targetHex;
        public double deltaE;
        public int absoluteDistance;
        public int tier;

        public BestMatch(String colorName, String targetHex, double deltaE, int absoluteDistance, int tier) {
            this.colorName = colorName;
            this.targetHex = targetHex;
            this.deltaE = deltaE;
            this.absoluteDistance = absoluteDistance;
            this.tier = tier;
        }
    }

    public static class ColorMatch {
        public String colorName;
        public String targetHex;
        public double deltaE;
        public int absoluteDistance;
        public int tier;
        public boolean isCustom;
        public boolean isFade;

        public ColorMatch(String colorName, String targetHex, double deltaE, int absoluteDistance, int tier) {
            this.colorName = colorName;
            this.targetHex = targetHex;
            this.deltaE = deltaE;
            this.absoluteDistance = absoluteDistance;
            this.tier = tier;
        }
    }

    public ArmorPiece copy() {
        ArmorPiece copy = new ArmorPiece();
        copy.uuid = uuid;
        copy.pieceName = pieceName;
        copy.hexcode = hexcode;
        copy.profileId = profileId;
        copy.timestamp = timestamp;
        copy.wordMatch = wordMatch;
        copy.specialPattern = specialPattern;
        if (chestLocation != null) copy.chestLocation = new ChestLocation(chestLocation.x, chestLocation.y, chestLocation.z);
        if (bestMatch != null) copy.bestMatch = new BestMatch(bestMatch.colorName, bestMatch.targetHex,
            bestMatch.deltaE, bestMatch.absoluteDistance, bestMatch.tier);
        if (allMatches != null) {
            copy.allMatches = new java.util.ArrayList<>(allMatches.size());
            for (ColorMatch match : allMatches) {
                if (match == null) {
                    copy.allMatches.add(null);
                    continue;
                }
                ColorMatch copied = new ColorMatch(match.colorName, match.targetHex, match.deltaE,
                    match.absoluteDistance, match.tier);
                copied.isCustom = match.isCustom;
                copied.isFade = match.isFade;
                copy.allMatches.add(copied);
            }
        }
        return copy;
    }

    public void applyAnalysis(ColorAnalyzer.AnalysisResult analysis) {
        applyBestMatch(analysis);
        applyTopMatches(analysis.top3Matches());
    }

    public void applyBestMatch(ColorAnalyzer.AnalysisResult analysis) {
        var match = analysis.bestMatch();
        if (match != null) setBestMatch(match.name(), match.targetHex(), match.deltaE(), match.absoluteDistance(), analysis.tier());
    }

    public void applyTopMatches(List<ColorAnalyzer.ColorMatch> matches) {
        allMatches = matches == null ? null : matches.stream().limit(3).map(match -> {
            ColorMatch stored = new ColorMatch(match.name(), match.targetHex(), match.deltaE(), match.absoluteDistance(), match.tier());
            stored.isCustom = match.isCustom();
            stored.isFade = match.isFade();
            return stored;
        }).collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    public String toExportLine() {
        String name = pieceName != null ? pieceName : "Unknown";
        String hex = hexcode != null ? "#" + hexcode.toUpperCase() : "#??????";
        String top = bestMatch == null ? "N/A" : bestMatch.colorName + " (ΔE: "
            + String.format("%.2f", bestMatch.deltaE) + " | Abs: " + bestMatch.absoluteDistance + ")";
        return name + " | " + hex + " | Top: " + top
            + (specialPattern != null ? " | Pattern: " + specialPattern : "") + "\n";
    }

    // Convenience method for rebuild commands
    public void setBestMatch(String colorName, String targetHex, double deltaE, int absoluteDistance, int tier) {
        this.bestMatch = new BestMatch(colorName, targetHex, deltaE, absoluteDistance, tier);
    }
}
