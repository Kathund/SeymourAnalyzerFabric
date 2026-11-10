package schnerry.seymouranalyzer.gambling;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class VisitorRewardTracker {
    record Piece(String uuid, long timestamp) {}

    private Map<String, Long> firstSeen = new HashMap<>();
    private boolean initialized;

    void observe(List<Piece> pieces, long now) {
        Map<String, Long> next = new HashMap<>();
        for (Piece piece : pieces) {
            next.put(piece.uuid(), firstSeen.getOrDefault(piece.uuid(), initialized ? now : Long.MIN_VALUE));
        }
        firstSeen = next;
        initialized = true;
    }

    String findReward(List<Piece> pieces, long triggeredAt) {
        String result = null;
        for (Piece piece : pieces) {
            // Chat and inventory packets can arrive in either order; reject old items moved into inventory.
            if (firstSeen.getOrDefault(piece.uuid(), Long.MIN_VALUE) < triggeredAt - 2000
                    || piece.timestamp() < triggeredAt - 5000 || piece.timestamp() > triggeredAt + 5000) continue;
            if (result != null && !result.equals(piece.uuid())) return null;
            result = piece.uuid();
        }
        return result;
    }

    void reset() {
        firstSeen.clear();
        initialized = false;
    }
}
