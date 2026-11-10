package schnerry.seymouranalyzer.gambling;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class VisitorRewardTrackerTest {
    private static final long NOW = 100_000;
    private final VisitorRewardTracker tracker = new VisitorRewardTracker();
    private final VisitorRewardTracker.Piece reward = new VisitorRewardTracker.Piece("reward", NOW);

    @Test
    void neverSelectsAnExistingPieceEvenWithARecentTimestamp() {
        tracker.observe(List.of(reward), NOW - 100);
        assertNull(tracker.findReward(List.of(reward), NOW));
    }

    @Test
    void acceptsInventoryBeforeChat() {
        tracker.observe(List.of(), NOW - 1000);
        tracker.observe(List.of(reward), NOW - 100);
        assertEquals("reward", tracker.findReward(List.of(reward), NOW));
    }

    @Test
    void acceptsInventoryAfterChatAndKeepsIdentityDuringDelay() {
        tracker.observe(List.of(), NOW - 1000);
        tracker.observe(List.of(reward), NOW + 200);
        tracker.observe(List.of(reward), NOW + 3000);
        assertEquals("reward", tracker.findReward(List.of(reward), NOW));
    }

    @Test
    void rejectsAnOldPieceMovedIntoInventory() {
        tracker.observe(List.of(), NOW - 1000);
        var old = new VisitorRewardTracker.Piece("old", NOW - 60_000);
        tracker.observe(List.of(old), NOW + 100);
        assertNull(tracker.findReward(List.of(old), NOW));
    }

    @Test
    void refusesToGuessBetweenTwoNewPieces() {
        tracker.observe(List.of(), NOW - 1000);
        var other = new VisitorRewardTracker.Piece("other", NOW + 100);
        tracker.observe(List.of(reward, other), NOW + 200);
        assertNull(tracker.findReward(List.of(reward, other), NOW));
    }

    @Test
    void rejectsAnArrivalFromAnEarlierTrade() {
        tracker.observe(List.of(), NOW - 10_000);
        tracker.observe(List.of(reward), NOW - 3000);
        assertNull(tracker.findReward(List.of(reward), NOW));
    }

    @Test
    void resettingTreatsTheNextInventoryAsBaseline() {
        tracker.observe(List.of(), NOW - 1000);
        tracker.reset();
        tracker.observe(List.of(reward), NOW + 100);
        assertNull(tracker.findReward(List.of(reward), NOW));
    }

    @Test
    void rejectsImplausibleFutureTimestampsAndMissingRewards() {
        tracker.observe(List.of(), NOW - 1000);
        var future = new VisitorRewardTracker.Piece("future", NOW + 60_000);
        tracker.observe(List.of(future), NOW + 100);
        assertNull(tracker.findReward(List.of(future), NOW));
        assertNull(tracker.findReward(List.of(), NOW));
    }
}
