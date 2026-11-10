package schnerry.seymouranalyzer.data;

import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;

public final class ChecklistMatcher {
    private ChecklistMatcher() {}

    public record Stage(String hex, List<String> requiredPieceTypes) {}
    public record Match(String uuid, ArmorPiece piece) {}
    record Candidate(int targetIndex, String uuid, ArmorPiece piece, double deltaE) {}

    public static List<Map<String, Match>> assign(List<Stage> stages, Map<String, ArmorPiece> collection,
                                                    BiPredicate<String, String> matchesPieceType) {
        List<Map<String, Match>> assignments = new ArrayList<>(stages.size());
        for (int index = 0; index < stages.size(); index++) assignments.add(new HashMap<>());

        List<Candidate> required = new ArrayList<>();
        List<Candidate> optional = new ArrayList<>();
        for (int typeIndex = 0; typeIndex < PieceTypeUtil.pieceTypes.length; typeIndex++) {
            String pieceType = PieceTypeUtil.pieceTypes[typeIndex];
            for (int stageIndex = 0; stageIndex < stages.size(); stageIndex++) {
                Stage stage = stages.get(stageIndex);
                for (Map.Entry<String, ArmorPiece> entry : collection.entrySet()) {
                    ArmorPiece piece = entry.getValue();
                    if (!matchesPieceType.test(piece.getPieceName(), pieceType)) continue;
                    double deltaE = ColorMath.calculateDeltaE(stage.hex(), piece.getHexcode());
                    if (deltaE <= 5.0) {
                        List<Candidate> candidates = stage.requiredPieceTypes().contains(pieceType) ? required : optional;
                        candidates.add(new Candidate(typeIndex * stages.size() + stageIndex, entry.getKey(), piece, deltaE));
                    }
                }
            }

        }
        Map<Integer, Match> targets = assignTargets(stages.size() * PieceTypeUtil.pieceTypes.length, required);
        Set<String> usedPieces = new HashSet<>();
        targets.values().forEach(match -> usedPieces.add(match.uuid()));
        optional.sort(Comparator.comparingInt(Candidate::targetIndex)
            .thenComparingDouble(Candidate::deltaE).thenComparing(Candidate::uuid));
        for (Candidate candidate : optional) {
            if (!targets.containsKey(candidate.targetIndex()) && usedPieces.add(candidate.uuid())) {
                targets.put(candidate.targetIndex(), new Match(candidate.uuid(), candidate.piece()));
            }
        }
        targets.forEach((index, match) -> assignments.get(index % stages.size())
            .put(PieceTypeUtil.pieceTypes[index / stages.size()], match));
        return assignments;
    }

    // Successive shortest augmenting paths maximize filled targets, then minimize total Delta E.
    static Map<Integer, Match> assignTargets(int targetCount, List<Candidate> candidates) {
        Map<Integer, Match> assignments = new HashMap<>();
        if (candidates.isEmpty()) return assignments;
        List<Candidate> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator.comparingInt(Candidate::targetIndex).thenComparing(Candidate::uuid)
            .thenComparingDouble(Candidate::deltaE)
            .thenComparing(candidate -> candidate.piece().getHexcode())
            .thenComparing(candidate -> candidate.piece().getPieceName()));
        Map<String, Integer> pieceNodes = new TreeMap<>();
        for (Candidate candidate : ordered) pieceNodes.put(candidate.uuid(), 0);
        int nextNode = targetCount;
        for (Map.Entry<String, Integer> entry : pieceNodes.entrySet()) entry.setValue(nextNode++);
        int source = nextNode++;
        int sink = nextNode++;
        List<List<Edge>> graph = new ArrayList<>(nextNode);
        for (int node = 0; node < nextNode; node++) graph.add(new ArrayList<>());
        for (int target = 0; target < targetCount; target++) addEdge(graph, source, target, 0, null);
        for (int node : pieceNodes.values()) addEdge(graph, node, sink, 0, null);
        for (Candidate candidate : ordered) {
            addEdge(graph, candidate.targetIndex(), pieceNodes.get(candidate.uuid()), candidate.deltaE(), candidate);
        }

        double[] potential = new double[nextNode];
        while (true) {
            double[] distances = new double[nextNode];
            Arrays.fill(distances, Double.POSITIVE_INFINITY);
            distances[source] = 0;
            Edge[] previous = new Edge[nextNode];
            PriorityQueue<Visit> queue = new PriorityQueue<>(Comparator.comparingDouble(Visit::distance)
                .thenComparingInt(Visit::node));
            queue.add(new Visit(source, 0));
            while (!queue.isEmpty()) {
                Visit visit = queue.remove();
                if (visit.distance() > distances[visit.node()]) continue;
                for (Edge edge : graph.get(visit.node())) {
                    if (!edge.available) continue;
                    // Reduced costs are nonnegative; clamp floating-point cancellation at zero.
                    double distance = visit.distance() + Math.max(0, edge.cost + potential[edge.from] - potential[edge.to]);
                    if (distance < distances[edge.to]) {
                        distances[edge.to] = distance;
                        previous[edge.to] = edge;
                        queue.add(new Visit(edge.to, distance));
                    }
                }
            }
            if (previous[sink] == null) break;
            for (int node = 0; node < nextNode; node++) {
                if (Double.isFinite(distances[node])) potential[node] += distances[node];
            }
            for (int node = sink; node != source; ) {
                Edge edge = previous[node];
                edge.available = false;
                edge.reverse.available = true;
                node = edge.from;
            }
        }
        for (int target = 0; target < targetCount; target++) {
            for (Edge edge : graph.get(target)) {
                if (edge.candidate != null && !edge.available) {
                    Candidate candidate = edge.candidate;
                    assignments.put(target, new Match(candidate.uuid(), candidate.piece()));
                }
            }
        }
        return assignments;
    }

    private record Visit(int node, double distance) {}

    private static final class Edge {
        final int from;
        final int to;
        final double cost;
        final Candidate candidate;
        Edge reverse;
        boolean available;

        Edge(int from, int to, double cost, Candidate candidate, boolean available) {
            this.from = from;
            this.to = to;
            this.cost = cost;
            this.candidate = candidate;
            this.available = available;
        }
    }

    private static void addEdge(List<List<Edge>> graph, int from, int to, double cost, Candidate candidate) {
        Edge forward = new Edge(from, to, cost, candidate, true);
        Edge reverse = new Edge(to, from, -cost, null, false);
        forward.reverse = reverse;
        reverse.reverse = forward;
        graph.get(from).add(forward);
        graph.get(to).add(reverse);
    }

    public static ChecklistCache.StageMatches toCacheStage(Stage stage, Map<String, Match> assignments) {
        ChecklistCache.StageMatches result = new ChecklistCache.StageMatches();
        result.stageHex = stage.hex();
        result.calculated = true;
        result.helmet = toCacheMatch(stage.hex(), assignments.get("helmet"));
        result.chestplate = toCacheMatch(stage.hex(), assignments.get("chestplate"));
        result.leggings = toCacheMatch(stage.hex(), assignments.get("leggings"));
        result.boots = toCacheMatch(stage.hex(), assignments.get("boots"));
        return result;
    }

    private static ChecklistCache.MatchInfo toCacheMatch(String hex, Match match) {
        if (match == null) return null;
        ArmorPiece piece = match.piece();
        return new ChecklistCache.MatchInfo(piece.getPieceName(), piece.getHexcode(),
            ColorMath.calculateDeltaE(hex, piece.getHexcode()), match.uuid());
    }
}
