package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class ThreePieceBestSetCalculatorTest {
    @Test
    void eachMissingSlotIsIrrelevantAndPiecesKeepCanonicalOrder() {
        for (int missing = 0; missing < 4; missing++) {
            List<ArmorPiece> input = new ArrayList<>();
            for (int slot = 0; slot < 4; slot++) {
                if (slot != missing) input.add(piece("piece" + slot, slot, "404040"));
            }
            var result = search(input.reversed());
            assertEquals(1, result.size());
            assertEquals(input.stream().map(ArmorPiece::getUuid).toList(), ids(result.getFirst()));
            assertEquals(0, result.getFirst().averageDeltaE());
            assertEquals(0, result.getFirst().averageAbsoluteDistance());
        }
    }

    @Test
    void ranksAllSubsetsTogetherBeforeConsumingSharedPieces() {
        List<ArmorPiece> input = List.of(piece("helmet", 0, "404040"), piece("chest", 1, "414141"),
            piece("legs", 2, "444444"), piece("boots", 3, "404040"));
        var result = search(input);
        assertEquals(1, result.size());
        assertEquals(List.of("helmet", "chest", "boots"), ids(result.getFirst()));
        assertScores(reference(input), result);

        List<ArmorPiece> everySubset = new ArrayList<>();
        String[] colors = {"202020", "606060", "A0A0A0", "E0E0E0"};
        for (int missing = 0; missing < 4; missing++) for (int slot = 0; slot < 4; slot++) {
            if (slot != missing) everySubset.add(piece(missing + ":" + slot, slot, colors[missing]));
        }
        var all = search(everySubset);
        assertEquals(4, all.size());
        assertScores(reference(everySubset), all);
        assertEquals(4, all.stream().map(set -> set.pieces().stream()
            .map(piece -> PieceTypeUtil.detectPieceType(piece.getPieceName())).toList()).distinct().count());
    }

    @Test
    void usesThreePairMeansAndDoesNotApplyUnderTwoFilter() {
        List<ArmorPiece> input = List.of(piece("h", 0, "404040"), piece("c", 1, "404040"),
            piece("l", 2, "4A4A4A"));
        var result = search(input);
        assertEquals(1, result.size());
        assertTrue(result.getFirst().averageDeltaE() > 2);
        assertEquals(ColorMath.calculateDeltaE("404040", "4A4A4A") * 2 / 3,
            result.getFirst().averageDeltaE(), 1e-12);
        assertEquals(20, result.getFirst().averageAbsoluteDistance());
        assertScores(reference(input), result);

        assertTrue(search(List.of(piece("h", 0, "404040"), piece("c", 1, "404040"),
            piece("l", 2, "505050"))).isEmpty());
    }

    @Test
    void uuidUniquenessAppliesWithinSetsAndAcrossAllSubsets() {
        List<ArmorPiece> input = new ArrayList<>(List.of(piece("same", 0, "404040"),
            piece("same", 1, "404040"), piece("legs", 2, "404040")));
        assertTrue(search(input).isEmpty());
        input.add(piece("chest", 1, "414141"));
        input.add(piece("boots", 3, "414141"));
        input.add(piece("helmet2", 0, "424242"));
        input.add(piece("legs2", 2, "424242"));
        input.add(piece("boots2", 3, "424242"));
        assertScores(reference(input), search(input));
    }

    @Test
    void sparseSearchMatchesIndependentExhaustiveGreedyReference() {
        Random random = new Random(3406);
        for (int sample = 0; sample < 64; sample++) {
            List<ArmorPiece> input = new ArrayList<>();
            int red = random.nextInt(256), green = random.nextInt(256), blue = random.nextInt(256);
            for (int slot = 0; slot < 4; slot++) {
                if (sample % 3 == 0 && slot == sample % 4) continue;
                for (int index = 0; index < 3; index++) {
                    String hex = String.format("%02X%02X%02X", Math.clamp(red + random.nextInt(25) - 12, 0, 255),
                        Math.clamp(green + random.nextInt(25) - 12, 0, 255),
                        Math.clamp(blue + random.nextInt(25) - 12, 0, 255));
                    input.add(piece(slot + ":" + index, slot, hex));
                }
            }
            assertScores(reference(input), search(input));
            assertScores(reference(input.reversed()), search(input.reversed()));
        }
    }

    @Test
    void limitsSelectionToTwoHundredWithoutEnumeratingDenseTriples() {
        List<ArmorPiece> input = new ArrayList<>();
        for (int slot = 0; slot < 3; slot++) for (int index = 0; index < 201; index++) {
            input.add(piece(slot + ":" + index, slot, "404040"));
        }
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            var result = search(input);
            assertEquals(200, result.size());
            assertEquals(600, result.stream().flatMap(set -> ids(set).stream()).distinct().count());
            assertTrue(result.stream().allMatch(set -> set.averageDeltaE() == 0));
        });
    }

    @Test
    void cancelsDuringPairPreparationAndDoesNotReturnPartialResults() {
        List<ArmorPiece> input = List.of(piece("h", 0, "404040"), piece("c", 1, "404040"),
            piece("l", 2, "404040"));
        assertThrows(CancellationException.class,
            () -> BestSetCalculator.findThreePieceSets(input, ignored -> {}, () -> true));
        AtomicBoolean cancelled = new AtomicBoolean();
        assertThrows(CancellationException.class, () -> BestSetCalculator.findThreePieceSets(input,
            progress -> { if (progress == 45) cancelled.set(true); }, cancelled::get));
    }

    private static List<BestSetCalculator.SetScore> search(List<ArmorPiece> input) {
        return BestSetCalculator.findThreePieceSets(input, ignored -> {}, () -> false);
    }

    private static List<BestSetCalculator.SetScore> reference(List<ArmorPiece> input) {
        List<List<ArmorPiece>> slots = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            slots.add(input.stream().filter(piece -> piece.getUuid() != null && piece.getHexcode() != null
                && type.equals(PieceTypeUtil.detectPieceType(piece.getPieceName()))).toList());
        }
        List<BestSetCalculator.SetScore> candidates = new ArrayList<>();
        for (int first = 0; first < 4; first++) for (int second = first + 1; second < 4; second++)
            for (int third = second + 1; third < 4; third++) {
                for (ArmorPiece a : slots.get(first)) for (ArmorPiece b : slots.get(second))
                    for (ArmorPiece c : slots.get(third)) {
                        List<ArmorPiece> pieces = List.of(a, b, c);
                        if (new HashSet<>(pieces.stream().map(ArmorPiece::getUuid).toList()).size() != 3) continue;
                        double delta = 0;
                        int absolute = 0;
                        boolean valid = true;
                        for (int i = 0; i < 3; i++) for (int j = i + 1; j < 3; j++) {
                            String left = pieces.get(i).getHexcode(), right = pieces.get(j).getHexcode();
                            double distance = ColorMath.calculateDeltaE(left, right);
                            valid &= distance <= 5;
                            delta += distance;
                            absolute += ColorMath.calculateAbsoluteDistance(left, right);
                        }
                        if (valid) candidates.add(new BestSetCalculator.SetScore(pieces, delta / 3, absolute / 3.0));
                    }
            }
        candidates.sort(Comparator.comparingDouble(BestSetCalculator.SetScore::averageDeltaE));
        List<BestSetCalculator.SetScore> selected = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (var candidate : candidates) {
            if (selected.size() == 200) break;
            if (ids(candidate).stream().anyMatch(used::contains)) continue;
            used.addAll(ids(candidate));
            selected.add(candidate);
        }
        return selected;
    }

    private static void assertScores(List<BestSetCalculator.SetScore> expected, List<BestSetCalculator.SetScore> actual) {
        assertEquals(expected.size(), actual.size());
        Set<String> used = new HashSet<>();
        for (int index = 0; index < expected.size(); index++) {
            assertEquals(ids(expected.get(index)), ids(actual.get(index)), "set " + index);
            assertEquals(expected.get(index).averageDeltaE(), actual.get(index).averageDeltaE(), 1e-12);
            assertEquals(expected.get(index).averageAbsoluteDistance(), actual.get(index).averageAbsoluteDistance(), 1e-12);
            for (String uuid : ids(actual.get(index))) assertTrue(used.add(uuid), "reused " + uuid);
        }
    }

    private static List<String> ids(BestSetCalculator.SetScore score) {
        return score.pieces().stream().map(ArmorPiece::getUuid).toList();
    }

    private static ArmorPiece piece(String uuid, int slot, String hex) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName("Seymour " + PieceTypeUtil.pieceTypes[slot]);
        piece.setHexcode(hex);
        return piece;
    }
}
