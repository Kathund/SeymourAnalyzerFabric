package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChecklistMatcherTest {
    @Test
    void assignsRequiredSlotsBeforeOptionalSlotsWithoutReusingPieces() {
        List<ChecklistMatcher.Stage> stages = List.of(
            new ChecklistMatcher.Stage("000000", List.of()),
            new ChecklistMatcher.Stage("000000", List.of("helmet")));
        Map<String, ArmorPiece> collection = new LinkedHashMap<>();
        collection.put("first", piece("first", "Seymour Helmet", "000000"));

        List<Map<String, ChecklistMatcher.Match>> assignments = ChecklistMatcher.assign(
            stages, collection, PieceTypeUtil::matchesPieceType);
        assertFalse(assignments.get(0).containsKey("helmet"));
        assertEquals("first", assignments.get(1).get("helmet").uuid());

        collection.put("second", piece("second", "Seymour Helmet", "000000"));
        assignments = ChecklistMatcher.assign(stages, collection, PieceTypeUtil::matchesPieceType);
        assertEquals("second", assignments.get(0).get("helmet").uuid());
        assertEquals("first", assignments.get(1).get("helmet").uuid());
        assertEquals("000000", ChecklistMatcher.toCacheStage(stages.get(1), assignments.get(1)).helmet.hex);
    }

    @Test
    void respectsTheCallersPieceTypeRule() {
        List<ChecklistMatcher.Stage> stages = List.of(new ChecklistMatcher.Stage("000000", List.of("helmet")));
        Map<String, ArmorPiece> collection = Map.of("cap", piece("cap", "Seymour Cap", "000000"));

        assertTrue(ChecklistMatcher.assign(stages, collection, PieceTypeUtil::matchesPieceType)
            .getFirst().containsKey("helmet"));
        assertFalse(ChecklistMatcher.assign(stages, collection, (name, type) -> false)
            .getFirst().containsKey("helmet"));
    }

    @Test
    void rearrangesEarlierMatchesToFillEveryRequiredSlotInEitherCollectionOrder() {
        List<String> types = List.of(PieceTypeUtil.pieceTypes);
        List<ChecklistMatcher.Stage> stages = List.of(
            new ChecklistMatcher.Stage("404040", types), new ChecklistMatcher.Stage("484848", types));
        LinkedHashMap<String, ArmorPiece> collection = new LinkedHashMap<>();
        for (String type : types) {
            collection.put(type + "-P", piece(type + "-P", "Seymour " + type, "404040"));
            collection.put(type + "-Q", piece(type + "-Q", "Seymour " + type, "383838"));
        }

        List<Map<String, ChecklistMatcher.Match>> result = ChecklistMatcher.assign(stages, collection,
            PieceTypeUtil::matchesPieceType);
        assertEquals(result, ChecklistMatcher.assign(stages, collection.reversed(), PieceTypeUtil::matchesPieceType));
        for (String type : types) {
            assertEquals(type + "-Q", result.get(0).get(type).uuid());
            assertEquals(type + "-P", result.get(1).get(type).uuid());
        }
        ChecklistCache.StageMatches cached = ChecklistMatcher.toCacheStage(stages.getFirst(), result.getFirst());
        assertEquals("383838", cached.helmet.hex);
        assertEquals("383838", cached.chestplate.hex);
        assertEquals("383838", cached.leggings.hex);
        assertEquals("383838", cached.boots.hex);
    }

    @Test
    void minimizesTotalDistanceAmongEquallyCompleteAssignments() {
        List<ChecklistMatcher.Candidate> candidates = List.of(
            candidate(0, "P", 0), candidate(0, "Q", 2), candidate(1, "P", 1), candidate(1, "Q", 4));
        Map<Integer, ChecklistMatcher.Match> result = ChecklistMatcher.assignTargets(2, candidates);
        assertEquals("Q", result.get(0).uuid());
        assertEquals("P", result.get(1).uuid());
    }

    @Test
    void resolvesEqualCostsDeterministically() {
        List<ChecklistMatcher.Stage> stages = List.of(
            new ChecklistMatcher.Stage("404040", List.of("helmet")),
            new ChecklistMatcher.Stage("404040", List.of("helmet")));
        LinkedHashMap<String, ArmorPiece> collection = new LinkedHashMap<>();
        collection.put("B", piece("B", "Seymour Helmet", "404040"));
        collection.put("A", piece("A", "Seymour Helmet", "404040"));
        List<Map<String, ChecklistMatcher.Match>> result = ChecklistMatcher.assign(stages, collection,
            PieceTypeUtil::matchesPieceType);
        assertEquals("A", result.get(0).get("helmet").uuid());
        assertEquals("B", result.get(1).get("helmet").uuid());
        assertEquals(result, ChecklistMatcher.assign(stages, collection.reversed(), PieceTypeUtil::matchesPieceType));
    }

    @Test
    void sharesUuidCapacityAcrossRequiredAndOptionalSlotTypes() {
        List<ChecklistMatcher.Stage> stages = List.of(
            new ChecklistMatcher.Stage("404040", List.of("helmet", "chestplate")),
            new ChecklistMatcher.Stage("404040", List.of()));
        Map<String, ArmorPiece> collection = Map.of(
            "P", piece("P", "Seymour Helmet Shirt", "404040"),
            "Q", piece("Q", "Seymour Helmet", "383838"));
        List<Map<String, ChecklistMatcher.Match>> result = ChecklistMatcher.assign(stages, collection,
            PieceTypeUtil::matchesPieceType);
        assertEquals("Q", result.get(0).get("helmet").uuid());
        assertEquals("P", result.get(0).get("chestplate").uuid());
        assertTrue(result.get(1).isEmpty());
        assertEquals(2, result.stream().mapToInt(Map::size).sum());
    }

    @Test
    void keepsOptionalStageOrderAndDoesNotTradeRequiredDistanceForOptionalCoverage() {
        List<ChecklistMatcher.Stage> stages = List.of(
            new ChecklistMatcher.Stage("484848", List.of()),
            new ChecklistMatcher.Stage("404040", List.of("helmet")),
            new ChecklistMatcher.Stage("383838", List.of()));
        Map<String, ArmorPiece> collection = Map.of(
            "P", piece("P", "Seymour Helmet", "404040"),
            "Q", piece("Q", "Seymour Helmet", "383838"));
        List<Map<String, ChecklistMatcher.Match>> result = ChecklistMatcher.assign(stages, collection,
            PieceTypeUtil::matchesPieceType);
        assertTrue(result.get(0).isEmpty());
        assertEquals("P", result.get(1).get("helmet").uuid());
        assertEquals("Q", result.get(2).get("helmet").uuid());

        stages = List.of(new ChecklistMatcher.Stage("404040", List.of()),
            new ChecklistMatcher.Stage("383838", List.of()));
        result = ChecklistMatcher.assign(stages, Map.of("Q", collection.get("Q")), PieceTypeUtil::matchesPieceType);
        assertEquals("Q", result.get(0).get("helmet").uuid());
        assertTrue(result.get(1).isEmpty());
    }

    @Test
    void agreesWithExhaustiveAssignmentsForEveryThreeByThreeEdgePattern() {
        for (int mask = 0; mask < 1 << 9; mask++) {
            List<ChecklistMatcher.Candidate> candidates = new ArrayList<>();
            for (int target = 0; target < 3; target++) {
                for (int piece = 0; piece < 3; piece++) {
                    int edge = target * 3 + piece;
                    if ((mask & (1 << edge)) != 0) {
                        candidates.add(candidate(target, "piece-" + piece, ((mask + edge * 7) % 11) / 3.0));
                    }
                }
            }
            assertOptimal(3, candidates);
        }
    }

    @Test
    void agreesWithExhaustiveAssignmentsForSmallFractionalCostGraphs() {
        Random random = new Random(404);
        for (int fixture = 0; fixture < 64; fixture++) {
            List<ChecklistMatcher.Candidate> candidates = new ArrayList<>();
            for (int target = 0; target < 4; target++) {
                for (int piece = 0; piece < 5; piece++) {
                    if (random.nextBoolean()) candidates.add(candidate(target, "piece-" + piece, random.nextDouble() * 5));
                }
            }
            assertOptimal(4, candidates);
        }
    }

    @Test
    void matchesDenseThirtyTwoStageFixtureWithoutReusingUuids() {
        List<ChecklistMatcher.Stage> stages = new ArrayList<>();
        Map<String, ArmorPiece> collection = new LinkedHashMap<>();
        for (int index = 0; index < 32; index++) {
            stages.add(new ChecklistMatcher.Stage("404040", List.of("helmet")));
            String uuid = "piece-" + index;
            collection.put(uuid, piece(uuid, "Seymour Helmet", "404040"));
        }
        List<Map<String, ChecklistMatcher.Match>> result = ChecklistMatcher.assign(stages, collection,
            PieceTypeUtil::matchesPieceType);
        assertEquals(32, result.stream().mapToInt(Map::size).sum());
        assertEquals(32, result.stream().map(stage -> stage.get("helmet").uuid()).distinct().count());
    }

    @Test
    void handlesEmptyAndOutOfRangeCandidates() {
        assertTrue(ChecklistMatcher.assign(List.of(), Map.of(), PieceTypeUtil::matchesPieceType).isEmpty());
        List<ChecklistMatcher.Stage> stages = List.of(new ChecklistMatcher.Stage("484848", List.of("helmet")));
        assertTrue(ChecklistMatcher.assign(stages, Map.of(), PieceTypeUtil::matchesPieceType).getFirst().isEmpty());
        assertTrue(ColorMath.calculateDeltaE("484848", "383838") > 5);
        assertTrue(ChecklistMatcher.assign(stages, Map.of("Q", piece("Q", "Seymour Helmet", "383838")),
            PieceTypeUtil::matchesPieceType).getFirst().isEmpty());
    }

    private static ChecklistMatcher.Candidate candidate(int target, String uuid, double distance) {
        return new ChecklistMatcher.Candidate(target, uuid, piece(uuid, "Seymour Helmet", "404040"), distance);
    }

    private static void assertOptimal(int targetCount, List<ChecklistMatcher.Candidate> candidates) {
        Map<Integer, ChecklistMatcher.Match> result = ChecklistMatcher.assignTargets(targetCount, candidates);
        Optimum expected = exhaustive(targetCount, candidates, 0, new HashSet<>());
        assertEquals(expected.count(), result.size(), candidates.toString());
        double distance = 0;
        Set<String> uuids = new HashSet<>();
        for (Map.Entry<Integer, ChecklistMatcher.Match> entry : result.entrySet()) {
            assertTrue(uuids.add(entry.getValue().uuid()));
            distance += candidates.stream().filter(candidate -> candidate.targetIndex() == entry.getKey()
                && candidate.uuid().equals(entry.getValue().uuid())).findFirst().orElseThrow().deltaE();
        }
        assertEquals(expected.distance(), distance, 1e-9, candidates.toString());
        List<ChecklistMatcher.Candidate> reversed = new ArrayList<>(candidates);
        Collections.reverse(reversed);
        assertEquals(result, ChecklistMatcher.assignTargets(targetCount, reversed));
    }

    private record Optimum(int count, double distance) {}

    private static Optimum exhaustive(int targetCount, List<ChecklistMatcher.Candidate> candidates,
                                      int target, Set<String> used) {
        if (target == targetCount) return new Optimum(0, 0);
        Optimum best = exhaustive(targetCount, candidates, target + 1, used);
        for (ChecklistMatcher.Candidate candidate : candidates) {
            if (candidate.targetIndex() != target || !used.add(candidate.uuid())) continue;
            Optimum remaining = exhaustive(targetCount, candidates, target + 1, used);
            used.remove(candidate.uuid());
            Optimum current = new Optimum(remaining.count() + 1, remaining.distance() + candidate.deltaE());
            if (current.count() > best.count()
                || current.count() == best.count() && current.distance() < best.distance()) best = current;
        }
        return best;
    }

    private static ArmorPiece piece(String uuid, String name, String hex) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName(name);
        piece.setHexcode(hex);
        return piece;
    }
}
