package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class CollectionRebuildTest {
    @org.junit.jupiter.api.Test
    void rebuildWorkerRunsSeparatelyAtBackgroundPriority() throws Exception {
        var observed = new java.util.concurrent.atomic.AtomicReference<Thread>();
        Thread worker = ColorDataRebuildManager.createWorker(() -> observed.set(Thread.currentThread()));
        assertEquals(Thread.MIN_PRIORITY + 2, worker.getPriority());
        worker.start();
        worker.join(5000);
        assertFalse(worker.isAlive());
        assertSame(worker, observed.get());
        assertNotSame(Thread.currentThread(), observed.get());
    }

    @TempDir Path directory;

    @ParameterizedTest
    @EnumSource(value = ColorDataRebuildManager.Type.class, names = {"WORDS", "PATTERN", "ANALYSIS", "MATCHES"})
    void failedSaveLeavesRebuiltDataDirtyForRetry(ColorDataRebuildManager.Type type) throws Exception {
        CollectionManager manager = manager();
        assertTrue(manager.save());
        Path file = directory.resolve("collection.json");
        Path backup = directory.resolve("original.json");
        Files.move(file, backup);
        Files.createDirectory(file);
        String original = Files.readString(backup);
        var feedback = new ArrayList<String>();

        assertThrows(IllegalStateException.class, () -> ColorDataRebuildManager.rebuild(manager, type,
            piece -> { piece.setWordMatch("rebuilt"); return true; }, () -> true, feedback::add));
        assertEquals(original, Files.readString(backup));
        assertTrue(feedback.getLast().contains("saving"));

        Files.delete(file);
        Files.move(backup, file);
        manager.forceSync();
        ArmorPiece restored = new CollectionManager(file.toFile()).getPiece("one");
        assertEquals("rebuilt", restored.getWordMatch());
        assertEquals("profile-a", restored.getProfileId());
        assertEquals(2, restored.getChestLocation().y);
    }

    @Test
    void concurrentLocationChangeRejectsEntireRebuildBatch() throws Exception {
        CollectionManager manager = manager();
        assertThrows(IllegalStateException.class, () -> ColorDataRebuildManager.rebuild(manager,
            ColorDataRebuildManager.Type.WORDS, piece -> {
                piece.setWordMatch("stale");
                manager.updatePieceLocation("one", new ArmorPiece.ChestLocation(4, 5, 6));
                return true;
            }, () -> true, text -> {}));
        assertNull(manager.getPiece("one").getWordMatch());
        assertEquals(5, manager.getPiece("one").getChestLocation().y);
        manager.forceSync();
        assertEquals(5, new CollectionManager(directory.resolve("collection.json").toFile())
            .getPiece("one").getChestLocation().y);
    }

    @Test
    void failedTransformationPublishesNoPartialChanges() throws Exception {
        CollectionManager manager = manager();
        String original = Files.readString(directory.resolve("collection.json"));
        assertThrows(IllegalArgumentException.class, () -> ColorDataRebuildManager.rebuild(manager,
            ColorDataRebuildManager.Type.PATTERN, piece -> {
                piece.setSpecialPattern("partial");
                throw new IllegalArgumentException("Bad fixture");
            }, () -> true, text -> {}));
        assertNull(manager.getPiece("one").getSpecialPattern());
        assertEquals(original, Files.readString(directory.resolve("collection.json")));
    }

    @Test
    void matchingRevisionTracksReplacementButNotLocationOrDerivedAnalysis() throws Exception {
        CollectionManager manager = manager();
        var original = manager.snapshot();
        manager.updatePieceLocation("one", new ArmorPiece.ChestLocation(7, 8, 9));
        assertEquals(original.fingerprint(), manager.snapshot().fingerprint());
        assertEquals(original.checklistRevision(), manager.getChecklistRevision());
        var batch = manager.snapshot();
        batch.pieces().get("one").setWordMatch("changed");
        manager.applyBatch(batch);
        assertEquals(original.checklistRevision(), manager.getChecklistRevision());
        assertEquals(original.fingerprint(), manager.snapshot().fingerprint());

        ArmorPiece replacement = new ArmorPiece();
        replacement.setUuid("two");
        replacement.setPieceName("Seymour Helmet");
        replacement.setHexcode("FFFFFF");
        manager.removePiece("one");
        manager.addPiece(replacement, "profile-a");
        assertEquals(1, manager.size());
        assertNotEquals(original.checklistRevision(), manager.getChecklistRevision());
        assertNotEquals(original.fingerprint(), manager.snapshot().fingerprint());
    }

    @Test
    void failedAndOutdatedCachePublicationsRemainRetryable() throws Exception {
        CollectionManager manager = manager();
        var snapshot = manager.snapshot();
        assertFalse(manager.publishChecklist(snapshot, () -> false));
        assertTrue(manager.checklistNeedsRefresh());
        assertTrue(manager.publishChecklist(snapshot, () -> true));
        assertFalse(manager.checklistNeedsRefresh());
        manager.removePiece("one");
        AtomicBoolean published = new AtomicBoolean();
        assertFalse(manager.publishChecklist(snapshot, () -> { published.set(true); return true; }));
        assertFalse(published.get());
        assertTrue(manager.checklistNeedsRefresh());
        assertTrue(manager.publishChecklist(manager.snapshot(), () -> true));
        assertFalse(manager.checklistNeedsRefresh());
    }

    @Test
    void colorVersionOnlyAdvancesAfterCacheAndCollectionSaveSucceed() throws Exception {
        CollectionManager manager = manager();
        assertTrue(manager.needsColorDataRebuild());
        assertThrows(IllegalStateException.class, () -> ColorDataRebuildManager.rebuild(manager,
            ColorDataRebuildManager.Type.COLORS, piece -> true, () -> false, text -> {}));
        assertEquals(0, manager.getColorDataVersion());
        assertTrue(manager.needsColorDataRebuild());
        assertEquals(1, ColorDataRebuildManager.rebuild(manager, ColorDataRebuildManager.Type.COLORS,
            piece -> true, () -> true, text -> {}));
        assertEquals(DataVersions.COLORS, manager.getColorDataVersion());
        assertFalse(new CollectionManager(directory.resolve("collection.json").toFile()).needsColorDataRebuild());
    }

    private CollectionManager manager() throws Exception {
        Path file = directory.resolve("collection.json");
        Files.writeString(file, """
            {"one":{"uuid":"one","pieceName":"Seymour Helmet","hexcode":"123456","profileId":"profile-a",
             "chestLocation":{"x":1,"y":2,"z":3}}}
            """);
        return new CollectionManager(file.toFile());
    }
}
