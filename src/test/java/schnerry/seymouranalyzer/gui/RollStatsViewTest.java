package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.gambling.RollStatsManager;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RollStatsViewTest {
    @Test
    void keepsAllHistoryAndDefaultsToNewestFirstWithoutMutatingTheInput() {
        List<RollStatsManager.RollRecord> records = new ArrayList<>();
        for (int index = 0; index < 1505; index++) records.add(record(index, "Item", "#123456", "Match", index, index));

        List<RollStatsManager.RollRecord> result = RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.TIME, false);

        assertEquals(1505, result.size());
        assertEquals(1504, result.getFirst().timestamp);
        assertEquals(0, result.getLast().timestamp);
        assertEquals(0, records.getFirst().timestamp);
    }

    @Test
    void sortsScoresNumericallyInBothDirectionsAndKeepsUnknownScoresLast() {
        RollStatsManager.RollRecord higher = record(1, "Item", "#123456", "Match", 10, 11);
        RollStatsManager.RollRecord lower = record(2, "Item", "#123456", "Match", 2, 3);
        RollStatsManager.RollRecord unknown = record(3, "Item", "#123456", "Match", Double.NaN, 0);
        List<RollStatsManager.RollRecord> records = List.of(higher, unknown, lower);

        assertEquals(List.of(lower, higher, unknown),
            RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.DELTA_E, true));
        assertEquals(List.of(higher, lower, unknown),
            RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.DELTA_E, false));
        assertEquals(List.of(unknown, lower, higher),
            RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.ABSOLUTE, true));
    }

    @Test
    void combinesSourceAndTextFiltersAcrossDisplayedFields() {
        RollStatsManager.RollRecord visitor = record(1, "Velvet Top Hat", "#D5FAF8", "Speedster Set", 3.46235, 14);
        visitor.source = RollStatsManager.Source.VISITOR;
        RollStatsManager.RollRecord command = record(2, "Oxford Shoes", "#D5FAF8", "Speedster Set", 3.46235, 14);
        List<RollStatsManager.RollRecord> records = List.of(visitor, command);

        assertEquals(List.of(visitor), RollStatsView.filterAndSort(records, RollStatsManager.Source.VISITOR,
            "speedster", RollStatsView.Column.TIME, false));
        assertEquals(List.of(command, visitor), RollStatsView.filterAndSort(records, null,
            "#d5faf8", RollStatsView.Column.TIME, false));
        assertEquals(List.of(visitor), RollStatsView.filterAndSort(records, null,
            "top hat", RollStatsView.Column.NAME, true));
        assertEquals(List.of(command, visitor), RollStatsView.filterAndSort(records, null,
            String.format("%.2f", 3.46235), RollStatsView.Column.TIME, false));
    }

    @Test
    void sortsTextAndHexColumnsCaseInsensitively() {
        RollStatsManager.RollRecord first = record(1, "alpha", "#001111", "Zebra", 2, 8);
        RollStatsManager.RollRecord second = record(2, "Beta", "#AABBCC", "aardvark", 3, 9);
        List<RollStatsManager.RollRecord> records = List.of(second, first);

        assertEquals(List.of(first, second), RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.NAME, true));
        assertEquals(List.of(first, second), RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.HEX, true));
        assertEquals(List.of(second, first), RollStatsView.filterAndSort(records, null, "", RollStatsView.Column.MATCH, true));
    }

    private static RollStatsManager.RollRecord record(long timestamp, String pieceType, String hex,
                                                      String match, double deltaE, int absolute) {
        RollStatsManager.RollRecord record = new RollStatsManager.RollRecord();
        record.timestamp = timestamp;
        record.source = RollStatsManager.Source.COMMAND;
        record.pieceType = pieceType;
        record.hex = hex;
        record.closestName = match;
        record.deltaE = deltaE;
        record.absoluteDistance = absolute;
        record.tier = "T2";
        return record;
    }
}
