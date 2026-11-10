package schnerry.seymouranalyzer.gui;

import schnerry.seymouranalyzer.gambling.RollStatsManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

final class RollStatsView {
    enum Column {
        SOURCE("Source", 20), NAME("Name", 100), HEX("Hex", 250), MATCH("Match", 350),
        DELTA_E("Delta E", 570), ABSOLUTE("Absolute", 650), TIME("Time", 740);

        final String label;
        final int x;

        Column(String label, int x) {
            this.label = label;
            this.x = x;
        }
    }

    private RollStatsView() {}

    static List<RollStatsManager.RollRecord> filterAndSort(List<RollStatsManager.RollRecord> rolls,
            RollStatsManager.Source source, String query, Column column, boolean ascending) {
        String search = query.strip().toLowerCase(Locale.ROOT);
        SimpleDateFormat timeFormat = new SimpleDateFormat("MM/dd HH:mm");
        List<RollStatsManager.RollRecord> result = new ArrayList<>();
        for (RollStatsManager.RollRecord roll : rolls) {
            if (source != null && roll.source != source) continue;
            if (!search.isEmpty()) {
                String searchable = safe(roll.pieceType) + " " + safe(roll.hex) + " " + safe(roll.closestName)
                    + " " + safe(roll.tier) + " " + (roll.source == null ? "" : roll.source.name())
                    + " " + String.format("%.2f", roll.deltaE) + " " + roll.absoluteDistance
                    + " " + timeFormat.format(new Date(roll.timestamp));
                if (!searchable.toLowerCase(Locale.ROOT).contains(search)) continue;
            }
            result.add(roll);
        }
        Comparator<RollStatsManager.RollRecord> comparator = switch (column) {
            case SOURCE -> Comparator.comparing(roll -> roll.source == null ? "" : roll.source.name());
            case NAME -> Comparator.comparing(roll -> safe(roll.pieceType), String.CASE_INSENSITIVE_ORDER);
            case HEX -> Comparator.comparing(roll -> safe(roll.hex).replace("#", ""), String.CASE_INSENSITIVE_ORDER);
            case MATCH -> Comparator.comparing(roll -> safe(roll.closestName), String.CASE_INSENSITIVE_ORDER);
            case DELTA_E -> Comparator.comparingDouble(roll -> roll.deltaE);
            case ABSOLUTE -> Comparator.comparingInt(roll -> roll.absoluteDistance);
            case TIME -> Comparator.comparingLong(roll -> roll.timestamp);
        };
        if (!ascending) comparator = comparator.reversed();
        if (column == Column.DELTA_E) {
            comparator = Comparator.<RollStatsManager.RollRecord>comparingInt(roll -> Double.isFinite(roll.deltaE) ? 0 : 1)
                .thenComparing(comparator);
        }
        result.sort(comparator.thenComparing(Comparator.comparingLong((RollStatsManager.RollRecord roll) -> roll.timestamp).reversed()));
        return result;
    }

    private static String safe(String text) { return text == null ? "" : text; }
}
