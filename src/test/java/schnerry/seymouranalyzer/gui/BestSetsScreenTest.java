package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.data.ArmorPiece;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BestSetsScreenTest {
    @Test
    void absoluteSortingCanBeSwitchedBackToDeltaForFullAndThreePieceSets() {
        for (int size : List.of(3, 4)) {
            var lowerAbs = matchingSet(size, "FFFFFF", "FFFEFF");
            var lowerDelta = matchingSet(size, "000000", "020000");
            assertTrue(lowerAbs.avgAbsoluteDistance < lowerDelta.avgAbsoluteDistance);
            assertTrue(lowerDelta.avgDeltaE < lowerAbs.avgDeltaE);
            var sets = new ArrayList<>(List.of(lowerDelta, lowerAbs));
            BestSetsScreen.sortSets(sets, true);
            assertEquals(List.of(lowerAbs, lowerDelta), sets);
            BestSetsScreen.sortSets(sets, false);
            assertEquals(List.of(lowerDelta, lowerAbs), sets);
        }
    }

    @Test
    void equalAbsoluteScoresUseDeltaAsTieBreaker() {
        var higherDelta = matchingSet(3, "FFFFFF", "FFFEFF");
        var lowerDelta = matchingSet(3, "000000", "000001");
        assertEquals(higherDelta.avgAbsoluteDistance, lowerDelta.avgAbsoluteDistance);
        assertTrue(lowerDelta.avgDeltaE < higherDelta.avgDeltaE);
        var sets = new ArrayList<>(List.of(higherDelta, lowerDelta));
        BestSetsScreen.sortSets(sets, true);
        assertEquals(List.of(lowerDelta, higherDelta), sets);
    }

    private static BestSetsScreen.ArmorSet matchingSet(int size, String base, String different) {
        List<ArmorPiece> pieces = new ArrayList<>();
        for (int slot = 0; slot < size; slot++) {
            pieces.add(piece(PieceTypeUtil.pieceTypes[slot], slot == size - 1 ? different : base));
        }
        return BestSetsScreen.toArmorSet(pieces);
    }

    @Test
    void threePieceRowsLeaveOnlyTheOmittedSlotEmpty() {
        for (String omitted : PieceTypeUtil.pieceTypes) {
            List<ArmorPiece> pieces = new ArrayList<>();
            for (String type : PieceTypeUtil.pieceTypes) {
                if (!type.equals(omitted)) pieces.add(piece(type, "404040"));
            }
            BestSetsScreen.ArmorSet set = BestSetsScreen.toArmorSet(pieces);
            ArmorPiece[] slots = {set.helmet, set.chestplate, set.leggings, set.boots};
            for (int slot = 0; slot < slots.length; slot++) {
                assertEquals(PieceTypeUtil.pieceTypes[slot].equals(omitted), slots[slot] == null);
            }
            assertEquals(0, set.avgDeltaE);
            assertEquals(0, set.avgAbsoluteDistance);
            assertEquals("404040", set.avgHex);
            assertEquals(set.avgHex, set.top3AvgHex);
            assertTrue(Double.isNaN(set.avgWithout2));
        }
    }

    @Test
    void threePieceScoresUseOnlyTheThreeExistingPairs() {
        var set = BestSetsScreen.toArmorSet(List.of(piece("boots", "424242"),
            piece("chestplate", "404040"), piece("leggings", "414141")));
        double expected = (ColorMath.calculateDeltaE("404040", "414141")
            + ColorMath.calculateDeltaE("404040", "424242")
            + ColorMath.calculateDeltaE("414141", "424242")) / 3;
        assertEquals(expected, set.avgDeltaE, 1e-12);
        assertEquals(4, set.avgAbsoluteDistance);
        assertEquals("414141", set.avgHex);
        assertNull(set.helmet);
    }

    private static ArmorPiece piece(String type, String hex) {
        ArmorPiece piece = new ArmorPiece();
        piece.setPieceName(type);
        piece.setHexcode(hex);
        return piece;
    }
}
