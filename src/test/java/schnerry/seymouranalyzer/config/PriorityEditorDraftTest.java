package schnerry.seymouranalyzer.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class PriorityEditorDraftTest {
    @TempDir
    Path directory;

    @Test
    void failedSaveKeepsDraftForRetryAndPreservesPreviousFile() throws Exception {
        ClothConfig config = new ClothConfig(directory.toFile());
        assertTrue(config.save());
        Path target = directory.resolve("config.json");
        Path backup = directory.resolve("previous.json");
        String original = java.nio.file.Files.readString(target);
        java.nio.file.Files.move(target, backup);
        java.nio.file.Files.createDirectory(target);
        var originalOrder = new ArrayList<>(config.getMatchPriorities());
        int originalColor = config.getHighlightColor(MatchPriority.SEARCH);
        var draft = new PriorityEditorScreen.Draft(config);
        draft.priorities.remove(MatchPriority.SEARCH);
        draft.priorities.add(MatchPriority.SEARCH);
        draft.colors.put(MatchPriority.SEARCH, 0x8045ABCD);
        assertFalse(draft.save(config));
        assertEquals(originalOrder, config.getMatchPriorities());
        assertEquals(originalColor, config.getHighlightColor(MatchPriority.SEARCH));
        assertEquals(original, java.nio.file.Files.readString(backup));
        assertEquals(MatchPriority.SEARCH, draft.priorities.getLast());
        assertEquals(0x8045ABCD, draft.colors.get(MatchPriority.SEARCH).intValue());
        java.nio.file.Files.delete(target);
        java.nio.file.Files.move(backup, target);
        assertTrue(draft.save(config));
        var reopened = new PriorityEditorScreen.Draft(new ClothConfig(directory.toFile()));
        assertEquals(draft.priorities, reopened.priorities);
        assertEquals(draft.colors, reopened.colors);
    }

    @Test
    void savedSearchPriorityAndColorSurviveAFullConfigReload() {
        ClothConfig config = new ClothConfig(directory.toFile());
        var draft = new PriorityEditorScreen.Draft(config);
        draft.priorities.remove(MatchPriority.SEARCH);
        draft.priorities.add(MatchPriority.SEARCH);
        draft.colors.put(MatchPriority.SEARCH, 0x8045ABCD);
        assertTrue(draft.save(config));
        var reopened = new PriorityEditorScreen.Draft(new ClothConfig(directory.toFile()));
        assertEquals(draft.priorities, reopened.priorities);
        assertEquals(0x8045ABCD, reopened.colors.get(MatchPriority.SEARCH).intValue());
    }

    @Test
    void editsAndResetStayLocalUntilApplied() {
        ClothConfig config = new ClothConfig(directory.toFile());
        var order = new ArrayList<>(config.getMatchPriorities());
        Collections.swap(order, 0, 1);
        config.setMatchPriorities(order);
        config.setHighlightColor(MatchPriority.WORD, 0x12345678);

        var draft = new PriorityEditorScreen.Draft(config);
        Collections.swap(draft.priorities, 1, 2);
        draft.colors.put(MatchPriority.WORD, 0x87654321);
        assertEquals(order, config.getMatchPriorities());
        assertEquals(0x12345678, config.getHighlightColor(MatchPriority.WORD));

        draft.reset();
        assertEquals(ClothConfig.getDefaultMatchPriorities(), draft.priorities);
        for (MatchPriority priority : MatchPriority.values()) {
            assertEquals(priority.getDefaultColor(), draft.colors.get(priority).intValue());
        }
        assertEquals(order, config.getMatchPriorities());
        assertEquals(0x12345678, config.getHighlightColor(MatchPriority.WORD));
    }

    @Test
    void applyCopiesOrderAndAllColorsTogether() {
        ClothConfig config = new ClothConfig(directory.toFile());
        var draft = new PriorityEditorScreen.Draft(config);
        Collections.swap(draft.priorities, 0, 1);
        draft.colors.put(MatchPriority.WORD, 0x12345678);
        draft.apply(config);

        assertEquals(draft.priorities, config.getMatchPriorities());
        for (MatchPriority priority : MatchPriority.values()) {
            assertEquals(draft.colors.get(priority).intValue(), config.getHighlightColor(priority));
        }
        var savedOrder = new ArrayList<>(config.getMatchPriorities());
        draft.reset();
        assertEquals(savedOrder, config.getMatchPriorities());
        assertEquals(0x12345678, config.getHighlightColor(MatchPriority.WORD));
    }
}
