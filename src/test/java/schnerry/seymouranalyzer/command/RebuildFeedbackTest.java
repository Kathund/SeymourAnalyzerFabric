package schnerry.seymouranalyzer.command;

import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RebuildFeedbackTest {
    private static net.minecraft.util.FormattedCharSequence text(String value) {
        return net.minecraft.util.FormattedCharSequence.forward(value, net.minecraft.network.chat.Style.EMPTY);
    }

    @Test
    void replacesOnlyOwnedWrappedLinesAndKeepsOlderScrollAnchor() {
        var previous = new GuiMessage(1, Component.literal("old"), null, null, null);
        var updated = new GuiMessage(2, Component.literal("updated"), null, null, null);
        var unrelated = new GuiMessage(3, Component.literal("unrelated"), null, null, null);
        var newer = new GuiMessage.Line(unrelated, text("newer"), true);
        var older = new GuiMessage.Line(unrelated, text("older"), true);
        var lines = new ArrayList<>(List.of(newer, new GuiMessage.Line(previous, text("old bottom"), true),
            new GuiMessage.Line(previous, text("old top"), false), older));
        var top = text("new top");
        var middle = text("new middle");
        var bottom = text("new bottom");
        int scroll = SeymourCommand.RebuildFeedback.replaceDisplayedLines(lines, previous, updated,
            List.of(top, middle, bottom), 3);
        assertEquals(5, lines.size());
        assertSame(newer, lines.getFirst());
        assertSame(older, lines.getLast());
        assertSame(bottom, lines.get(1).content());
        assertSame(middle, lines.get(2).content());
        assertSame(top, lines.get(3).content());
        assertTrue(lines.get(1).endOfEntry());
        assertFalse(lines.get(3).endOfEntry());
        assertTrue(lines.subList(1, 4).stream().allMatch(line -> line.parent() == updated));
        assertEquals(4, scroll);
    }

    @Test
    void shrinkingOwnedMessagePreservesBottomOrClampsAnchorInsideIt() {
        var previous = new GuiMessage(1, Component.literal("old"), null, null, null);
        var updated = new GuiMessage(2, Component.literal("new"), null, null, null);
        for (int scroll : List.of(0, 1, 2)) {
            var lines = new ArrayList<>(List.of(new GuiMessage.Line(previous, text("bottom"), true),
                new GuiMessage.Line(previous, text("middle"), false), new GuiMessage.Line(previous, text("top"), false)));
            assertEquals(0, SeymourCommand.RebuildFeedback.replaceDisplayedLines(lines, previous, updated,
                List.of(text("single")), scroll));
            assertEquals(1, lines.size());
        }
    }

    @Test
    void hiddenOrEvictedDisplayedMessageIsNotInsertedIntoOtherLines() {
        var previous = new GuiMessage(1, Component.literal("old"), null, null, null);
        var updated = new GuiMessage(2, Component.literal("new"), null, null, null);
        var other = new GuiMessage.Line(updated, text("unrelated"), true);
        var lines = new ArrayList<>(List.of(other));
        assertEquals(1, SeymourCommand.RebuildFeedback.replaceDisplayedLines(lines, previous, updated,
            List.of(text("new")), 1));
        assertEquals(List.of(other), lines);
    }

    @Test
    void coalescesPendingProgressIntoOneClientTaskWithoutLosingCompletion() {
        var tasks = new java.util.ArrayDeque<Runnable>();
        var displayed = new ArrayList<String>();
        var feedback = new SeymourCommand.RebuildFeedback(tasks::add, displayed::add);
        feedback.update("preparing");
        for (int index = 0; index < 1000; index++) feedback.update("progress " + index);
        feedback.update("finished");
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertEquals(List.of("finished"), displayed);
        assertTrue(tasks.isEmpty());
        feedback.update("new rebuild");
        tasks.remove().run();
        assertEquals(List.of("finished", "new rebuild"), displayed);
    }

    @Test
    void schedulesProgressArrivingWhileThePreviousUpdateIsDisplayed() {
        var tasks = new java.util.ArrayDeque<Runnable>();
        var displayed = new ArrayList<String>();
        var holder = new SeymourCommand.RebuildFeedback[1];
        holder[0] = new SeymourCommand.RebuildFeedback(tasks::add, text -> {
            displayed.add(text);
            if (text.equals("starting")) holder[0].update("finished");
        });
        holder[0].update("starting");
        tasks.remove().run();
        assertEquals(1, tasks.size());
        tasks.remove().run();
        assertEquals(List.of("starting", "finished"), displayed);
        assertTrue(tasks.isEmpty());
    }

    @Test
    void replacesTheStoredMessageEvenWhenChatCopiedOrDecoratedItsText() {
        var submitted = Component.literal("preparing");
        var stored = new GuiMessage(1, submitted.copy().append(" decorated"), null, null, null);
        var unrelated = new GuiMessage(2, Component.literal("another message"), null, null, null);
        var messages = new ArrayList<>(List.of(unrelated, stored));
        var progress = SeymourCommand.RebuildFeedback.replaceMessage(messages, stored,
            Component.literal("500/16051"), 3);
        assertEquals("500/16051", messages.get(1).content().getString());
        assertSame(unrelated, messages.getFirst());
        var complete = SeymourCommand.RebuildFeedback.replaceMessage(messages, progress,
            Component.literal("Rebuilt words for 16051 pieces"), 4);
        assertEquals(2, messages.size());
        assertSame(complete, messages.get(1));
        assertEquals(4, complete.addedTime());
        assertSame(stored.source(), complete.source());
        assertSame(stored.tag(), complete.tag());
    }

    @Test
    void missingProgressMessageLeavesOtherChatMessagesUntouched() {
        var previous = new GuiMessage(1, Component.literal("preparing"), null, null, null);
        var unrelated = new GuiMessage(2, Component.literal("another message"), null, null, null);
        var messages = new ArrayList<>(List.of(unrelated));
        assertNull(SeymourCommand.RebuildFeedback.replaceMessage(messages, previous,
            Component.literal("finished"), 3));
        assertEquals(List.of(unrelated), messages);
    }
}
