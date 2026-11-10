package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.data.ArmorPiece;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatabaseDupeSortTest {
    @Test
    void equalDeltaGroupsStayTogetherInBothDirections() {
        for (var input : List.of(List.of("AAAAAA", "BBBBBB", "BBBBBB", "AAAAAA"),
                List.of("AAAAAA", "BBBBBB", "AAAAAA", "BBBBBB"))) {
            var pieces = new ArrayList<>(input.stream().map(hex -> piece(hex, 0)).toList());
            DatabaseScreen.sortDuplicateGroupsByDelta(pieces, true);
            assertEquals(List.of("AAAAAA", "AAAAAA", "BBBBBB", "BBBBBB"), hexes(pieces));
            DatabaseScreen.sortDuplicateGroupsByDelta(pieces, false);
            assertEquals(List.of("BBBBBB", "BBBBBB", "AAAAAA", "AAAAAA"), hexes(pieces));
        }
    }

    @Test
    void differentSlotScoresAndRoundedTiesCannotSplitAGroup() {
        var pieces = new ArrayList<>(List.of(piece("AAAAAA", 1.001), piece("BBBBBB", 1.002),
            piece("AAAAAA", 3), piece("BBBBBB", 1.003), piece("CCCCCC", .5), piece("CCCCCC", 4)));
        DatabaseScreen.sortDuplicateGroupsByDelta(pieces, true);
        assertEquals(List.of("CCCCCC", "CCCCCC", "AAAAAA", "AAAAAA", "BBBBBB", "BBBBBB"), hexes(pieces));
        DatabaseScreen.sortDuplicateGroupsByDelta(pieces, false);
        assertEquals(List.of("BBBBBB", "BBBBBB", "AAAAAA", "AAAAAA", "CCCCCC", "CCCCCC"), hexes(pieces));
    }

    @Test
    void missingMatchesStayWithTheirHexGroup() {
        ArmorPiece missing = piece("AAAAAA", 0);
        missing.setBestMatch(null);
        var pieces = new ArrayList<>(List.of(missing, piece("BBBBBB", 2), piece("AAAAAA", 1)));
        DatabaseScreen.sortDuplicateGroupsByDelta(pieces, true);
        assertEquals(List.of("AAAAAA", "AAAAAA", "BBBBBB"), hexes(pieces));
    }

    private static List<String> hexes(List<ArmorPiece> pieces) {
        return pieces.stream().map(ArmorPiece::getHexcode).toList();
    }

    private static ArmorPiece piece(String hex, double delta) {
        ArmorPiece piece = new ArmorPiece();
        piece.setHexcode(hex);
        piece.setBestMatch(new ArmorPiece.BestMatch("Match", hex, delta, 0, 0));
        return piece;
    }
}
