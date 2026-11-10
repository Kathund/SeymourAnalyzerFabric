package schnerry.seymouranalyzer.data;

import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.*;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

/** Shared pairwise-distance search with greedy, UUID-disjoint selection. */
public final class BestSetCalculator {
    public static final double MAX_DELTA_E = 5.0;
    private BestSetCalculator() {}

    public record SetScore(List<ArmorPiece> pieces, double averageDeltaE, double averageAbsoluteDistance) {}
    private record Candidate(int[] indices, double average) {}
    private record SubsetCandidate(int subset, Candidate candidate) {}
    private record Cell(int l, int a, int b) {
        static Cell of(ColorMath.LAB lab) {
            double size = MAX_DELTA_E + 1e-9;
            return new Cell((int) Math.floor(lab.L() / size), (int) Math.floor(lab.a() / size), (int) Math.floor(lab.b() / size));
        }
    }

    public static List<SetScore> findUnderTwoSets(Collection<ArmorPiece> input) {
        return findUnderTwoSets(input, ignored -> {});
    }

    public static List<SetScore> findUnderTwoSets(Collection<ArmorPiece> input, IntConsumer progress) {
        return findSets(input, true, progress);
    }

    public static List<SetScore> findSets(Collection<ArmorPiece> input, boolean underTwo, IntConsumer progress) {
        return findSets(input, underTwo, progress, () -> false);
    }

    public static List<SetScore> findSets(Collection<ArmorPiece> input, boolean underTwo,
                                         IntConsumer progress, BooleanSupplier cancelled) {
        List<List<ArmorPiece>> slots = new ArrayList<>();
        for (String ignored : PieceTypeUtil.pieceTypes) slots.add(new ArrayList<>());
        for (ArmorPiece piece : input) {
            checkCancelled(cancelled);
            if (piece.getHexcode() == null || piece.getUuid() == null) continue;
            int slot = Arrays.asList(PieceTypeUtil.pieceTypes).indexOf(PieceTypeUtil.detectPieceType(piece.getPieceName()));
            if (slot >= 0) slots.get(slot).add(piece);
        }
        if (slots.stream().anyMatch(List::isEmpty)) {
            progress.accept(100);
            return List.of();
        }
        Search search = new Search(slots, cancelled);
        List<List<ColorMath.LAB>> labs = slots.stream().map(pieces -> pieces.stream()
            .map(piece -> ColorMath.hexToLab(piece.getHexcode())).toList()).toList();
        progress.accept(5);
        int prepared = 0;
        for (int first = 0; first < 4; first++) for (int second = first + 1; second < 4; second++) {
            search.pairs[first][second] = new PairDistances(slots.get(first), slots.get(second),
                labs.get(first), labs.get(second), cancelled);
            progress.accept(5 + ++prepared * 40 / 6);
        }
        PriorityQueue<Candidate> candidates = new PriorityQueue<>((first, second) -> {
            int comparison = Double.compare(first.average, second.average);
            for (int slot = 0; comparison == 0 && slot < 4; slot++) {
                comparison = Integer.compare(first.indices[slot], second.indices[slot]);
            }
            return comparison;
        });
        int lastProgress = 45;
        double limit = underTwo ? 2.0 : Double.POSITIVE_INFINITY;
        for (int helmet = 0; helmet < slots.getFirst().size(); helmet++) {
            Candidate candidate = search.find(helmet, limit);
            if (candidate != null) candidates.add(candidate);
            int current = 45 + (helmet + 1) * 15 / slots.getFirst().size();
            if (current > lastProgress) {
                progress.accept(current);
                lastProgress = current;
            }
        }
        int possibleSets = slots.stream().mapToInt(List::size).min().orElse(0);
        List<SetScore> selected = new ArrayList<>();
        while (!candidates.isEmpty() && (underTwo || selected.size() < 100)) {
            checkCancelled(cancelled);
            Candidate candidate = candidates.remove();
            if (search.used.contains(slots.getFirst().get(candidate.indices[0]).getUuid())) continue;
            boolean stale = false;
            for (int slot = 1; slot < 4; slot++) {
                if (search.used.contains(slots.get(slot).get(candidate.indices[slot]).getUuid())) stale = true;
            }
            if (stale) {
                Candidate replacement = search.find(candidate.indices[0], limit);
                if (replacement != null) candidates.add(replacement);
                continue;
            }
            List<ArmorPiece> pieces = new ArrayList<>();
            for (int slot = 0; slot < 4; slot++) pieces.add(slots.get(slot).get(candidate.indices[slot]));
            int absolute = 0;
            for (int first = 0; first < 4; first++) for (int second = first + 1; second < 4; second++) {
                absolute += ColorMath.calculateAbsoluteDistance(pieces.get(first).getHexcode(), pieces.get(second).getHexcode());
            }
            selected.add(new SetScore(List.copyOf(pieces), candidate.average, absolute / 6.0));
            pieces.forEach(piece -> search.used.add(piece.getUuid()));
            int current = 60 + selected.size() * 39 / possibleSets;
            if (current > lastProgress) {
                progress.accept(current);
                lastProgress = current;
            }
        }
        progress.accept(100);
        return selected;
    }

    public static List<SetScore> findThreePieceSets(Collection<ArmorPiece> input, IntConsumer progress,
                                                   BooleanSupplier cancelled) {
        List<List<ArmorPiece>> slots = new ArrayList<>();
        for (String ignored : PieceTypeUtil.pieceTypes) slots.add(new ArrayList<>());
        for (ArmorPiece piece : input) {
            checkCancelled(cancelled);
            if (piece.getHexcode() == null || piece.getUuid() == null) continue;
            int slot = Arrays.asList(PieceTypeUtil.pieceTypes).indexOf(PieceTypeUtil.detectPieceType(piece.getPieceName()));
            if (slot >= 0) slots.get(slot).add(piece);
        }
        if (slots.stream().filter(pieces -> !pieces.isEmpty()).count() < 3) {
            progress.accept(100);
            return List.of();
        }
        List<List<ColorMath.LAB>> labs = slots.stream().map(pieces -> pieces.stream()
            .map(piece -> ColorMath.hexToLab(piece.getHexcode())).toList()).toList();
        PairDistances[][] pairs = new PairDistances[4][4];
        progress.accept(5);
        int prepared = 0;
        for (int first = 0; first < 4; first++) for (int second = first + 1; second < 4; second++) {
            pairs[first][second] = new PairDistances(slots.get(first), slots.get(second),
                labs.get(first), labs.get(second), cancelled);
            progress.accept(5 + ++prepared * 40 / 6);
        }
        Set<String> used = new HashSet<>();
        List<Search> searches = new ArrayList<>();
        for (int first = 0; first < 4; first++) for (int second = first + 1; second < 4; second++)
            for (int third = second + 1; third < 4; third++) {
                int[] subset = {first, second, third};
                List<List<ArmorPiece>> subsetSlots = Arrays.stream(subset).mapToObj(slots::get).toList();
                if (subsetSlots.stream().anyMatch(List::isEmpty)) continue;
                Search search = new Search(subsetSlots, cancelled, used);
                for (int a = 0; a < 3; a++) for (int b = a + 1; b < 3; b++) {
                    search.pairs[a][b] = pairs[subset[a]][subset[b]];
                }
                searches.add(search);
            }
        PriorityQueue<SubsetCandidate> candidates = new PriorityQueue<>((first, second) -> {
            int comparison = Double.compare(first.candidate.average, second.candidate.average);
            if (comparison == 0) comparison = Integer.compare(first.subset, second.subset);
            for (int slot = 0; comparison == 0 && slot < 3; slot++) {
                comparison = Integer.compare(first.candidate.indices[slot], second.candidate.indices[slot]);
            }
            return comparison;
        });
        int roots = searches.stream().mapToInt(search -> search.slots.getFirst().size()).sum();
        int searched = 0;
        int lastProgress = 45;
        for (int subset = 0; subset < searches.size(); subset++) {
            Search search = searches.get(subset);
            for (int root = 0; root < search.slots.getFirst().size(); root++) {
                Candidate candidate = search.find(root, Double.POSITIVE_INFINITY);
                if (candidate != null) candidates.add(new SubsetCandidate(subset, candidate));
                int current = 45 + ++searched * 15 / roots;
                if (current > lastProgress) {
                    progress.accept(current);
                    lastProgress = current;
                }
            }
        }
        List<SetScore> selected = new ArrayList<>();
        int possibleSets = Math.min(200, slots.stream().mapToInt(List::size).sum() / 3);
        while (!candidates.isEmpty() && selected.size() < 200) {
            checkCancelled(cancelled);
            SubsetCandidate entry = candidates.remove();
            Search search = searches.get(entry.subset);
            Candidate candidate = entry.candidate;
            if (used.contains(search.slots.getFirst().get(candidate.indices[0]).getUuid())) continue;
            List<ArmorPiece> pieces = new ArrayList<>();
            for (int slot = 0; slot < 3; slot++) pieces.add(search.slots.get(slot).get(candidate.indices[slot]));
            if (pieces.stream().anyMatch(piece -> used.contains(piece.getUuid()))) {
                Candidate replacement = search.find(candidate.indices[0], Double.POSITIVE_INFINITY);
                if (replacement != null) candidates.add(new SubsetCandidate(entry.subset, replacement));
                continue;
            }
            int absolute = 0;
            for (int first = 0; first < 3; first++) for (int second = first + 1; second < 3; second++) {
                absolute += ColorMath.calculateAbsoluteDistance(pieces.get(first).getHexcode(), pieces.get(second).getHexcode());
            }
            selected.add(new SetScore(List.copyOf(pieces), candidate.average, absolute / 3.0));
            pieces.forEach(piece -> used.add(piece.getUuid()));
            int current = 60 + selected.size() * 39 / possibleSets;
            if (current > lastProgress) {
                progress.accept(current);
                lastProgress = current;
            }
        }
        progress.accept(100);
        return selected;
    }

    private static void checkCancelled(BooleanSupplier cancelled) {
        if (Thread.currentThread().isInterrupted() || cancelled.getAsBoolean()) throw new CancellationException();
    }

    private static final class PairDistances {
        final List<Map<Integer, Double>> rows = new ArrayList<>();
        final int[][] neighbours;
        final double[] firstMinimum;
        double minimum = Double.POSITIVE_INFINITY;

        PairDistances(List<ArmorPiece> first, List<ArmorPiece> second, List<ColorMath.LAB> firstLabs,
                      List<ColorMath.LAB> secondLabs, BooleanSupplier cancelled) {
            neighbours = new int[first.size()][];
            firstMinimum = new double[first.size()];
            Arrays.fill(firstMinimum, Double.POSITIVE_INFINITY);
            Map<Cell, List<Integer>> grid = new HashMap<>();
            for (int index = 0; index < second.size(); index++) {
                checkCancelled(cancelled);
                grid.computeIfAbsent(Cell.of(secondLabs.get(index)), ignored -> new ArrayList<>()).add(index);
            }
            for (int a = 0; a < first.size(); a++) {
                checkCancelled(cancelled);
                Map<Integer, Double> row = new HashMap<>();
                Cell origin = Cell.of(firstLabs.get(a));
                for (int l = -1; l <= 1; l++) for (int ab = -1; ab <= 1; ab++) for (int b = -1; b <= 1; b++) {
                    for (int index : grid.getOrDefault(new Cell(origin.l + l, origin.a + ab, origin.b + b), List.of())) {
                        checkCancelled(cancelled);
                        if (first.get(a).getUuid().equals(second.get(index).getUuid())) continue;
                        double delta = ColorMath.calculateDeltaEWithLab(firstLabs.get(a), secondLabs.get(index));
                        if (delta > MAX_DELTA_E) continue;
                        row.put(index, delta);
                        firstMinimum[a] = Math.min(firstMinimum[a], delta);
                        minimum = Math.min(minimum, delta);
                    }
                }
                rows.add(row);
                neighbours[a] = row.keySet().stream().mapToInt(Integer::intValue).sorted().toArray();
            }
        }

        double distance(int first, int second) {
            return rows.get(first).getOrDefault(second, Double.POSITIVE_INFINITY);
        }
    }

    private static final class Search {
        final List<List<ArmorPiece>> slots;
        final PairDistances[][] pairs;
        final Set<String> used;
        final int[] current;
        final int pairCount;
        final BooleanSupplier cancelled;
        int[] best;
        double bestAverage;

        Search(List<List<ArmorPiece>> slots, BooleanSupplier cancelled) {
            this(slots, cancelled, new HashSet<>());
        }

        Search(List<List<ArmorPiece>> slots, BooleanSupplier cancelled, Set<String> used) {
            this.slots = slots;
            this.cancelled = cancelled;
            this.used = used;
            pairs = new PairDistances[slots.size()][slots.size()];
            current = new int[slots.size()];
            pairCount = slots.size() * (slots.size() - 1) / 2;
        }

        Candidate find(int helmet, double limit) {
            checkCancelled(cancelled);
            if (used.contains(slots.getFirst().get(helmet).getUuid())) return null;
            best = null;
            bestAverage = limit;
            current[0] = helmet;
            visit(1);
            return best == null ? null : new Candidate(best, bestAverage);
        }

        void visit(int depth) {
            checkCancelled(cancelled);
            double lowerBound = 0;
            // Keep the pair sum order identical for bounds and completed scores.
            for (int first = 0; first < slots.size(); first++) for (int second = first + 1; second < slots.size(); second++) {
                PairDistances pair = pairs[first][second];
                lowerBound += second < depth ? pair.distance(current[first], current[second])
                    : first < depth ? pair.firstMinimum[current[first]] : pair.minimum;
            }
            double average = lowerBound / pairCount;
            if (average >= bestAverage) return;
            if (depth == slots.size()) {
                bestAverage = average;
                best = current.clone();
                return;
            }
            int[] available = pairs[0][depth].neighbours[current[0]];
            for (int previous = 1; previous < depth; previous++) {
                int[] other = pairs[previous][depth].neighbours[current[previous]];
                if (other.length < available.length) available = other;
            }
            for (int index : available) {
                String uuid = slots.get(depth).get(index).getUuid();
                if (used.contains(uuid)) continue;
                boolean duplicate = false;
                for (int previous = 0; previous < depth; previous++) {
                    if (uuid.equals(slots.get(previous).get(current[previous]).getUuid())) duplicate = true;
                }
                if (duplicate) continue;
                current[depth] = index;
                visit(depth + 1);
            }
        }
    }
}
