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

import static org.junit.jupiter.api.Assertions.*;

class BestSetCalculatorTest {
    @Test
    void sparseSearchMatchesFullReferenceAcrossLabCellsAndLazyReplacements() {
        Random random = new Random(2606);
        for (int sample = 0; sample < 96; sample++) {
            int red = random.nextInt(256), green = random.nextInt(256), blue = random.nextInt(256);
            List<ArmorPiece> pieces = new ArrayList<>();
            for (String type : PieceTypeUtil.pieceTypes) {
                for (int index = 0; index < 4; index++) {
                    String hex = String.format("%02X%02X%02X", Math.clamp(red + random.nextInt(31) - 15, 0, 255),
                        Math.clamp(green + random.nextInt(31) - 15, 0, 255), Math.clamp(blue + random.nextInt(31) - 15, 0, 255));
                    pieces.add(piece(type + index, type, hex));
                }
            }
            for (List<ArmorPiece> input : List.of(pieces, pieces.reversed())) {
                for (boolean underTwo : List.of(false, true)) {
                    assertScores(reference(input, underTwo), BestSetCalculator.findSets(input, underTwo, ignored -> {}));
                }
            }
        }
    }

    @Test
    void manyDistinctExactSetsDoNotRepeatAGlobalSearchAfterEachSelection() {
        List<ArmorPiece> pieces = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) for (int index = 0; index < 1000; index++) {
            String hex = String.format("%02X%02X%02X", index * 31 % 256,
                (index / 256 * 83 + index * 17) % 256, index * 23 % 256);
            pieces.add(piece(type + index, type, hex));
        }
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            var sets = BestSetCalculator.findUnderTwoSets(pieces);
            assertEquals(1000, sets.size());
            assertTrue(sets.stream().allMatch(set -> set.averageDeltaE() == 0));
            assertEquals(4000, sets.stream().flatMap(set -> set.pieces().stream()).map(ArmorPiece::getUuid).distinct().count());
        });
    }

    @Test
    void weightKeepsCumulativeAbsoluteDistanceBonuses() throws Exception {
        var calculate = WeightCalculator.class.getDeclaredMethod("addBestSetBonuses",
            List.class, List.class, java.util.function.IntConsumer.class);
        calculate.setAccessible(true);
        int[] differences = {0, 2, 4, 6, 8};
        double[] expected = {86, 36, 16, 6, 1};
        for (int index = 0; index < differences.length; index++) {
            List<ArmorPiece> pieces = set("404040", "404040", "404040",
                String.format("%02X4040", 64 + differences[index]));
            assertEquals(expected[index], (double) calculate.invoke(null, pieces, new ArrayList<>(),
                (java.util.function.IntConsumer) ignored -> {}));
        }
    }

    @Test
    void limitsSelectedSetsOnlyInNormalMode() {
        List<ArmorPiece> pieces = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            for (int index = 0; index < 101; index++) pieces.add(piece(type + index, type, "404040"));
        }
        assertEquals(100, BestSetCalculator.findSets(pieces, false, ignored -> {}).size());
        assertEquals(101, BestSetCalculator.findUnderTwoSets(pieces).size());
    }

    @Test
    void cancelsAfterPairPreparationBeforeSelectingSets() {
        java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
        assertThrows(CancellationException.class, () -> BestSetCalculator.findSets(
            set("404040", "404040", "404040", "404040"), true,
            progress -> { if (progress == 45) cancelled.set(true); }, cancelled::get));
    }

    @Test
    void matchesExhaustiveReferenceForSmallVariedCollections() {
        Random random = new Random(606);
        for (int sample = 0; sample < 24; sample++) {
            List<ArmorPiece> input = new ArrayList<>();
            for (String type : PieceTypeUtil.pieceTypes) {
                int count = 2 + random.nextInt(2);
                for (int index = 0; index < count; index++) {
                    String hex = String.format("%02X%02X%02X", 62 + random.nextInt(12),
                        62 + random.nextInt(12), 62 + random.nextInt(12));
                    input.add(piece(type + index, type, hex));
                }
            }
            for (boolean underTwo : List.of(false, true)) {
                assertScores(reference(input, underTwo), BestSetCalculator.findSets(input, underTwo, ignored -> {}));
            }
            assertScores(reference(input, true), BestSetCalculator.findUnderTwoSets(input));
        }
    }

    @Test
    void preservesMeanAbsoluteDistanceOfAllSixPairs() {
        List<ArmorPiece> input = set("404040", "414040", "404240", "404043");
        List<BestSetCalculator.SetScore> result = BestSetCalculator.findUnderTwoSets(input);
        assertEquals(1, result.size());
        assertEquals(3.0, result.getFirst().averageAbsoluteDistance(), 1e-12);
        assertScores(reference(input, true), result);
    }

    @Test
    void keepsPairwiseFiveAndMeanTwoAsSeparateFilters() {
        List<ArmorPiece> underTwo = set("404040", "404040", "404040", "484848");
        assertTrue(ColorMath.calculateDeltaE("404040", "484848") < 4);
        assertEquals(1, BestSetCalculator.findUnderTwoSets(underTwo).size());

        List<ArmorPiece> aboveTwo = set("404040", "404040", "404040", "4A4A4A");
        double nearDistance = ColorMath.calculateDeltaE("404040", "4A4A4A");
        assertTrue(nearDistance > 4 && nearDistance <= 5);
        assertTrue(BestSetCalculator.findUnderTwoSets(aboveTwo).isEmpty());
        assertEquals(1, BestSetCalculator.findSets(aboveTwo, false, ignored -> {}).size());

        List<ArmorPiece> badPair = set("404040", "404040", "404040", "505050");
        double farDistance = ColorMath.calculateDeltaE("404040", "505050");
        assertTrue(farDistance > 5 && farDistance / 2 < 5);
        assertTrue(BestSetCalculator.findSets(badPair, false, ignored -> {}).isEmpty());
    }

    @Test
    void neverReusesAnUuidWithinOrBetweenSets() {
        List<ArmorPiece> input = new ArrayList<>(set("404040", "404040", "404040", "404040"));
        input.get(1).setUuid(input.getFirst().getUuid());
        assertTrue(BestSetCalculator.findUnderTwoSets(input).isEmpty());
        input.add(piece("other-chest", "chestplate", "404040"));
        input.add(piece("other-helmet", "helmet", "414141"));
        input.add(piece("other-legs", "leggings", "414141"));
        input.add(piece("other-boots", "boots", "414141"));
        assertScores(reference(input, true), BestSetCalculator.findUnderTwoSets(input));
    }

    @Test
    void preservesInputEncounterOrderWhenScoresTie() {
        List<ArmorPiece> input = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            input.add(piece(type + "-second", type, "404040"));
            input.add(piece(type + "-first", type, "404040"));
        }
        List<BestSetCalculator.SetScore> result = BestSetCalculator.findUnderTwoSets(input);
        assertScores(reference(input, true), result);
        assertEquals(List.of("helmet-second", "chestplate-second", "leggings-second", "boots-second"),
            ids(result.getFirst()));
    }

    @Test
    void denseEqualColorsSelectEveryAvailableSetInsteadOfTruncatingCandidates() {
        List<ArmorPiece> input = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            for (int index = 0; index < 12; index++) input.add(piece(type + index, type, "404040"));
        }
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            for (boolean underTwo : List.of(false, true)) {
                List<BestSetCalculator.SetScore> result = BestSetCalculator.findSets(input, underTwo, ignored -> {});
                assertEquals(12, result.size());
                assertScores(reference(input, underTwo), result);
            }
        });
    }

    @Test
    void cancellationDoesNotReturnAPartialSelection() {
        List<ArmorPiece> input = set("404040", "404040", "404040", "404040");
        assertThrows(CancellationException.class,
            () -> BestSetCalculator.findSets(input, true, ignored -> {}, () -> true));
    }

    private static List<BestSetCalculator.SetScore> reference(List<ArmorPiece> input, boolean underTwo) {
        List<List<ArmorPiece>> slots = new ArrayList<>();
        for (String type : PieceTypeUtil.pieceTypes) {
            slots.add(input.stream().filter(p -> p.getUuid() != null && p.getHexcode() != null
                && type.equals(PieceTypeUtil.detectPieceType(p.getPieceName()))).toList());
        }
        List<BestSetCalculator.SetScore> candidates = new ArrayList<>();
        for (ArmorPiece h : slots.get(0)) for (ArmorPiece c : slots.get(1))
            for (ArmorPiece l : slots.get(2)) for (ArmorPiece b : slots.get(3)) {
                List<ArmorPiece> pieces = List.of(h, c, l, b);
                if (new HashSet<>(pieces.stream().map(ArmorPiece::getUuid).toList()).size() != 4) continue;
                double deltaSum = 0;
                int absSum = 0;
                boolean valid = true;
                for (int i = 0; i < 4; i++) for (int j = i + 1; j < 4; j++) {
                    String first = pieces.get(i).getHexcode();
                    String second = pieces.get(j).getHexcode();
                    double distance = ColorMath.calculateDeltaE(first, second);
                    valid &= distance <= 5;
                    deltaSum += distance;
                    absSum += ColorMath.calculateAbsoluteDistance(first, second);
                }
                if (valid && (!underTwo || deltaSum / 6 < 2)) {
                    candidates.add(new BestSetCalculator.SetScore(pieces, deltaSum / 6, absSum / 6.0));
                }
            }
        candidates.sort(Comparator.comparingDouble(BestSetCalculator.SetScore::averageDeltaE));
        List<BestSetCalculator.SetScore> selected = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (BestSetCalculator.SetScore candidate : candidates) {
            if (!underTwo && selected.size() == 100) break;
            if (ids(candidate).stream().anyMatch(used::contains)) continue;
            used.addAll(ids(candidate));
            selected.add(candidate);
        }
        return selected;
    }

    private static void assertScores(List<BestSetCalculator.SetScore> expected,
                                     List<BestSetCalculator.SetScore> actual) {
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

    private static List<ArmorPiece> set(String... hexes) {
        List<ArmorPiece> result = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            String type = PieceTypeUtil.pieceTypes[index];
            result.add(piece(type, type, hexes[index]));
        }
        return result;
    }

    private static ArmorPiece piece(String uuid, String type, String hex) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName("Seymour " + type);
        piece.setHexcode(hex);
        return piece;
    }
}
