package schnerry.seymouranalyzer.scanner;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ChestSpaceTrackerTest {
    @TempDir
    Path directory;

    @Test
    void pendingClickSurvivesIdleTicksAndBindsAtValidityBoundary() {
        ChestSpaceTracker tracker = tracker();
        Object screen = new Object();
        BlockPos clicked = new BlockPos(1, 2, 3);
        tracker.recordStorageInteraction(clicked, 1000);

        assertFalse(tracker.updateOpenContainer(null, false, 1100));
        assertFalse(tracker.updateOpenContainer(null, false, 1500));
        assertTrue(tracker.updateOpenContainer(screen, true, 2000));
        assertEquals(clicked, tracker.getCurrentOpenChestPos(screen));
        assertNull(tracker.getCurrentOpenChestPos(new Object()));
    }

    @Test
    void sameScreenKeepsItsAnchorAndNextScreenConsumesTheNextClick() {
        ChestSpaceTracker tracker = tracker();
        Object first = new Object();
        Object second = new Object();
        BlockPos firstPos = new BlockPos(1, 2, 3);
        BlockPos secondPos = new BlockPos(4, 5, 6);
        tracker.recordStorageInteraction(firstPos, 1000);
        tracker.updateOpenContainer(first, true, 1100);
        tracker.recordStorageInteraction(secondPos, 1200);

        assertFalse(tracker.updateOpenContainer(first, true, 1300));
        assertEquals(firstPos, tracker.getCurrentOpenChestPos(first));
        assertTrue(tracker.updateOpenContainer(second, true, 1400));
        assertNull(tracker.getCurrentOpenChestPos(first));
        assertEquals(secondPos, tracker.getCurrentOpenChestPos(second));
    }

    @Test
    void transitionWithoutClickCannotInheritAnAnchor() {
        ChestSpaceTracker tracker = tracker();
        Object first = new Object();
        Object second = new Object();
        tracker.recordStorageInteraction(new BlockPos(1, 2, 3), 1000);
        tracker.updateOpenContainer(first, true, 1100);

        assertTrue(tracker.updateOpenContainer(second, true, 1200));
        assertNull(tracker.getCurrentOpenChestPos(second));
        assertNull(tracker.getCurrentOpenChestPos(first));
        assertTrue(tracker.getCurrentOpenChestPositions().isEmpty());
    }

    @Test
    void excludedScreenConsumesPendingClick() {
        ChestSpaceTracker tracker = tracker();
        Object excluded = new Object();
        Object next = new Object();
        tracker.recordStorageInteraction(new BlockPos(1, 2, 3), 1000);

        assertTrue(tracker.updateOpenContainer(excluded, false, 1100));
        assertNull(tracker.getCurrentOpenChestPos(excluded));
        tracker.updateOpenContainer(next, true, 1200);
        assertNull(tracker.getCurrentOpenChestPos(next));
    }

    @Test
    void expiredAndBackwardsClockClicksAreRejectedAndConsumed() {
        ChestSpaceTracker tracker = tracker();
        Object expired = new Object();
        tracker.recordStorageInteraction(new BlockPos(1, 2, 3), 1000);
        tracker.updateOpenContainer(expired, true, 2001);
        assertNull(tracker.getCurrentOpenChestPos(expired));

        Object backwards = new Object();
        tracker.recordStorageInteraction(new BlockPos(4, 5, 6), 3000);
        tracker.updateOpenContainer(backwards, true, 2999);
        assertNull(tracker.getCurrentOpenChestPos(backwards));
        Object next = new Object();
        tracker.updateOpenContainer(next, true, 3100);
        assertNull(tracker.getCurrentOpenChestPos(next));
    }

    @Test
    void resetClearsBoundAndPendingPositions() {
        ChestSpaceTracker tracker = tracker();
        Object screen = new Object();
        tracker.recordStorageInteraction(new BlockPos(1, 2, 3), 1000);
        tracker.updateOpenContainer(screen, true, 1100);
        tracker.recordStorageInteraction(new BlockPos(4, 5, 6), 1200);

        tracker.reset();

        assertNull(tracker.getCurrentOpenChestPos(screen));
        assertTrue(tracker.getCurrentOpenChestPositions().isEmpty());
        assertTrue(tracker.updateOpenContainer(screen, true, 1300));
        assertNull(tracker.getCurrentOpenChestPos(screen));
    }

    @Test
    void nonStorageInteractionClearsPendingPosition() {
        ChestSpaceTracker tracker = tracker();
        Object screen = new Object();
        tracker.recordStorageInteraction(new BlockPos(1, 2, 3), 1000);
        tracker.recordStorageInteraction(null, 1100);

        tracker.updateOpenContainer(screen, true, 1200);

        assertNull(tracker.getCurrentOpenChestPos(screen));
    }

    private ChestSpaceTracker tracker() {
        return new ChestSpaceTracker(directory.resolve("chest_cache.json").toFile());
    }
}
