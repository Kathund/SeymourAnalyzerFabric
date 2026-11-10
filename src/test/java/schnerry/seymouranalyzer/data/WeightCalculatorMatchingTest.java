package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WeightCalculatorMatchingTest {
    @Test
    void maximizesRequiredSlotsAtEachWeightThresholdInEitherInputOrder() {
        List<WeightCalculator.ChecklistTarget> targets = new ArrayList<>();
        List<ArmorPiece> pieces = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            targets.add(new WeightCalculator.ChecklistTarget(type + "-A", "404040", type));
            targets.add(new WeightCalculator.ChecklistTarget(type + "-B", "484848", type));
            pieces.add(piece(type + "-P", "Seymour " + type, "404040"));
            pieces.add(piece(type + "-Q", "Seymour " + type, "383838"));
        }

        for (List<ArmorPiece> input : List.of(pieces, pieces.reversed())) {
            WeightCalculator.ChecklistPieceIndex index = WeightCalculator.ChecklistPieceIndex.create(input);
            assertEquals(8, WeightCalculator.maximumMatches(targets, index, 5));
            assertEquals(4, WeightCalculator.maximumMatches(targets, index, 2));
        }
    }

    @Test
    void neverReusesUuidsOrTheExistingAnonymousPieceIdentity() {
        List<WeightCalculator.ChecklistTarget> targets = List.of(
            new WeightCalculator.ChecklistTarget("A", "404040", "helmet"),
            new WeightCalculator.ChecklistTarget("B", "404040", "helmet"),
            new WeightCalculator.ChecklistTarget("C", "404040", "helmet"));
        List<ArmorPiece> pieces = List.of(
            piece("P", "Seymour Helmet", "404040"), piece("P", "Seymour Helmet", "404040"),
            piece(null, "Seymour Helmet", "404040"), piece("", "Seymour Helmet", "404040"));

        assertEquals(2, WeightCalculator.maximumMatches(targets, WeightCalculator.ChecklistPieceIndex.create(pieces), 5));
        assertEquals(2, WeightCalculator.maximumMatches(targets,
            WeightCalculator.ChecklistPieceIndex.create(pieces.reversed()), 2));
    }

    @Test
    void keepsInclusiveDistanceLimitsAndFiltersByIndexedSlotAndColor() {
        List<WeightCalculator.ChecklistTarget> targets = List.of(
            new WeightCalculator.ChecklistTarget("A", "404040", "helmet"));
        List<ArmorPiece> pieces = List.of(
            piece("near", "Seymour Cap", "383838"), piece("wrong-slot", "Seymour Boots", "404040"),
            piece("far", "Seymour Helmet", "FFFFFF"));
        WeightCalculator.ChecklistPieceIndex index = WeightCalculator.ChecklistPieceIndex.create(pieces);
        double distance = ColorMath.calculateDeltaE("404040", "383838");

        assertEquals(1, WeightCalculator.maximumMatches(targets, index, 5));
        assertEquals(0, WeightCalculator.maximumMatches(targets, index, 2));
        assertEquals(1, WeightCalculator.maximumMatches(targets, index, distance));
        assertEquals(0, WeightCalculator.maximumMatches(targets, index, Math.nextDown(distance)));
        assertEquals(0, WeightCalculator.maximumMatches(targets,
            WeightCalculator.ChecklistPieceIndex.create(List.of()), 5));
    }

    private static ArmorPiece piece(String uuid, String name, String hex) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName(name);
        piece.setHexcode(hex);
        return piece;
    }
}
