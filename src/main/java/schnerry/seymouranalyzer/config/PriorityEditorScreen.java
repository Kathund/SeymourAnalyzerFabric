package schnerry.seymouranalyzer.config;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import schnerry.seymouranalyzer.gui.ModScreen;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.gui.ScrollbarRenderer;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Custom GUI screen for editing match priorities with drag-and-drop reordering
 */
public class PriorityEditorScreen extends ModScreen {
    private final Draft draft;
    private final List<MatchPriority> priorities;
    private int scrollOffset;
    private boolean draggingScrollbar;
    private boolean saveFailed;

    static final class Draft {
        final List<MatchPriority> priorities;
        final EnumMap<MatchPriority, Integer> colors = new EnumMap<>(MatchPriority.class);

        Draft(ClothConfig config) {
            priorities = new ArrayList<>(config.getMatchPriorities());
            for (MatchPriority priority : MatchPriority.values()) {
                colors.put(priority, config.getHighlightColor(priority));
            }
        }

        void reset() {
            priorities.clear();
            priorities.addAll(ClothConfig.getDefaultMatchPriorities());
            for (MatchPriority priority : MatchPriority.values()) {
                colors.put(priority, priority.getDefaultColor());
            }
        }

        boolean save(ClothConfig config) {
            Draft previous = new Draft(config);
            apply(config);
            if (config.save()) return true;
            previous.apply(config);
            return false;
        }

        void apply(ClothConfig config) {
            config.setMatchPriorities(new ArrayList<>(priorities));
            colors.forEach((priority, color) -> {
                if (color == priority.getDefaultColor()) config.resetHighlightColor(priority);
                else config.setHighlightColor(priority, color);
            });
        }
    }

    private int draggedIndex = -1;
    private int hoveredIndex = -1;
    private double dragStartY = 0;
    private double currentDragY = 0;
    private int dragOriginY;

    private static final int ITEM_HEIGHT = 30;
    private static final int ITEM_SPACING = 2;
    private static final int LIST_WIDTH = 400;
    private static final int LIST_START_Y = 60;
    private static final int SWATCH_SIZE = 16;

    public PriorityEditorScreen(Screen parent) {
        super(Component.literal("Match Priority Editor"), parent);
        this.draft = new Draft(ClothConfig.getInstance());
        this.priorities = draft.priorities;
    }

    @Override
    protected void init() {
        super.init();

        scrollOffset = viewport().clampOffset(scrollOffset, priorities.size());
        draggedIndex = -1;
        draggingScrollbar = false;

        // Save button
        this.addRenderableWidget(Button.builder(Component.literal("Save"), button -> saveChanges())
            .bounds(this.width / 2 - 155, this.height - 28, 150, 20).build());

        // Cancel button
        this.addRenderableWidget(Button.builder(Component.literal("Cancel"), button -> this.onClose())
            .bounds(this.width / 2 + 5, this.height - 28, 150, 20).build());

        // Reset to defaults button – resets both priority order AND all highlight colors
        this.addRenderableWidget(Button.builder(Component.literal("Reset All to Defaults"), button -> {
            draft.reset();
            scrollOffset = 0;
        }).bounds(this.width / 2 - 90, this.height - 52, 180, 20).build());
    }

    private void saveChanges() {
        try {
            ClothConfig config = ClothConfig.getInstance();
            saveFailed = !draft.save(config);
            if (saveFailed) return;
            if (minecraft != null && minecraft.player != null) {
                minecraft.player.sendSystemMessage(Component.literal("§a[Seymour] Priority order and colors saved."));
            }
            onClose();
        } catch (Exception exception) {
            saveFailed = true;
            SeymourAnalyzer.LOGGER.error("Failed to save priority settings; keeping the draft open", exception);
        }
    }

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float delta) {
        // Title
        guiGraphics.centeredText(this.font, this.title, this.width / 2, 15, 0xFFFFFFFF);

        // Instructions
        guiGraphics.centeredText(this.font,
            Component.literal("Drag to reorder • Higher = Priority for highlights"),
            this.width / 2, 35, 0xFFAAAAAA);

        if (saveFailed) {
            guiGraphics.centeredText(this.font, "Save failed; check the log. Your draft is still open.",
                this.width / 2, 47, 0xFFFF5555);
        }
        int listX = (this.width - LIST_WIDTH) / 2;
        var viewport = viewport();
        scrollOffset = viewport.clampOffset(scrollOffset, priorities.size());
        hoveredIndex = draggedIndex == -1 ? indexAt(mouseX, mouseY) : -1;

        guiGraphics.enableScissor(listX, viewport.top(), listX + LIST_WIDTH, viewport.bottom());
        for (int i = scrollOffset; i < Math.min(priorities.size(), scrollOffset + viewport.visibleItems()); i++) {
            if (i != draggedIndex) {
                renderPriorityItem(guiGraphics, priorities.get(i), listX, viewport.rowY(i, scrollOffset), i);
            }
        }
        if (draggedIndex >= 0 && draggedIndex < priorities.size()) {
            int dragY = (int) (dragOriginY + currentDragY - dragStartY);
            renderPriorityItem(guiGraphics, priorities.get(draggedIndex), listX, dragY, draggedIndex);
        }
        guiGraphics.disableScissor();
        ScrollbarRenderer.renderVerticalScrollbar(guiGraphics, listX + LIST_WIDTH + 4,
            viewport.top(), viewport.height(), scrollOffset, priorities.size(), viewport.visibleItems());

        super.render(guiGraphics, mouseX, mouseY, delta);
    }

    private void renderPriorityItem(GuiGraphicsExtractor guiGraphics, MatchPriority priority, int x, int y, int index) {
        boolean isHovered = index == hoveredIndex || index == draggedIndex;
        boolean isDragged = index == draggedIndex;

        // Background
        int bgColor = isDragged ? 0x88444444 : (isHovered ? 0x66333333 : 0x44222222);
        guiGraphics.fill(x, y, x + LIST_WIDTH, y + ITEM_HEIGHT, bgColor);

        // Border - draw manually since drawBorder was removed in 1.21.10
        int borderColor = isDragged ? 0xFFFFFFFF : (isHovered ? 0xFF888888 : 0xFF444444);
        guiGraphics.fill(x, y, x + LIST_WIDTH, y + 1, borderColor);
        guiGraphics.fill(x, y + ITEM_HEIGHT - 1, x + LIST_WIDTH, y + ITEM_HEIGHT, borderColor);
        guiGraphics.fill(x, y, x + 1, y + ITEM_HEIGHT, borderColor);
        guiGraphics.fill(x + LIST_WIDTH - 1, y, x + LIST_WIDTH, y + ITEM_HEIGHT, borderColor);

        // Priority number
        String priorityNum = "#" + (index + 1);
        guiGraphics.text(this.font, priorityNum, x + 8, y + 6, 0xFFFFAA00);

        // Display name
        guiGraphics.text(this.font, priority.getDisplayName(), x + 40, y + 6, 0xFFFFFFFF);

        // Description
        guiGraphics.text(this.font, priority.getDescription(), x + 40, y + 17, 0xFF888888);

        // ── Color swatch ─────────────────────────────────────────────────────
        int swatchX = getSwatchX(x);
        int swatchY = y + (ITEM_HEIGHT - SWATCH_SIZE) / 2;
        int color = draft.colors.get(priority);
        // Checkerboard background (to show alpha)
        for (int cx = 0; cx < SWATCH_SIZE; cx += 4) {
            for (int cy = 0; cy < SWATCH_SIZE; cy += 4) {
                boolean checker = ((cx / 4) + (cy / 4)) % 2 == 0;
                guiGraphics.fill(swatchX + cx, swatchY + cy,
                        swatchX + cx + 4, swatchY + cy + 4,
                        checker ? 0xFFAAAAAA : 0xFF666666);
            }
        }
        guiGraphics.fill(swatchX, swatchY, swatchX + SWATCH_SIZE, swatchY + SWATCH_SIZE, color);
        // Swatch border
        guiGraphics.fill(swatchX - 1,             swatchY - 1,             swatchX + SWATCH_SIZE + 1, swatchY,                  0xFFCCCCCC);
        guiGraphics.fill(swatchX - 1,             swatchY + SWATCH_SIZE,   swatchX + SWATCH_SIZE + 1, swatchY + SWATCH_SIZE + 1, 0xFFCCCCCC);
        guiGraphics.fill(swatchX - 1,             swatchY - 1,             swatchX,                   swatchY + SWATCH_SIZE + 1, 0xFFCCCCCC);
        guiGraphics.fill(swatchX + SWATCH_SIZE,   swatchY - 1,             swatchX + SWATCH_SIZE + 1, swatchY + SWATCH_SIZE + 1, 0xFFCCCCCC);

        // Drag handle (three lines)
        //noinspection ConstantValue - isDragged is evaluated at render time and can be true
        if (isHovered || isDragged) {
            int handleX = x + LIST_WIDTH - 20;
            int handleY = y + 10;
            for (int i = 0; i < 3; i++) {
                guiGraphics.fill(handleX, handleY + i * 3, handleX + 12, handleY + i * 3 + 1, 0xFF888888);
            }
        }
    }

    /** Returns the left X of the color swatch for row at list origin x. */
    private int getSwatchX(int rowX) {
        return rowX + LIST_WIDTH - 20 - SWATCH_SIZE - 8;
    }

    private ScrollbarRenderer.Viewport viewport() {
        return ScrollbarRenderer.viewport(this.height, LIST_START_Y, 60, ITEM_HEIGHT + ITEM_SPACING);
    }

    private int indexAt(double mouseX, double mouseY) {
        int listX = (this.width - LIST_WIDTH) / 2;
        var viewport = viewport();
        if (mouseX < listX || mouseX >= listX + LIST_WIDTH) return -1;
        int index = viewport.indexAt(mouseY, scrollOffset, priorities.size());
        return index >= 0 && mouseY < viewport.rowY(index, scrollOffset) + ITEM_HEIGHT ? index : -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isOutOfBounds) {
        if (click.button() == 0) {
            int listX = (this.width - LIST_WIDTH) / 2;
            var viewport = viewport();
            if (viewport.maxScroll(priorities.size()) > 0 &&
                ScrollbarRenderer.isMouseOverScrollbar(click.x(), click.y(), listX + LIST_WIDTH + 4,
                    viewport.top(), viewport.height())) {
                draggingScrollbar = true;
                scrollFromScrollbar(click.y());
                return true;
            }
            int index = indexAt(click.x(), click.y());
            if (index >= 0) {
                int itemY = viewport.rowY(index, scrollOffset);
                int swatchX = getSwatchX(listX);
                int swatchY = itemY + (ITEM_HEIGHT - SWATCH_SIZE) / 2;
                if (click.x() >= swatchX && click.x() < swatchX + SWATCH_SIZE &&
                    click.y() >= swatchY && click.y() < swatchY + SWATCH_SIZE) {
                    MatchPriority priority = priorities.get(index);
                    if (this.minecraft != null) {
                        this.minecraft.gui.setScreen(new ColorPickerScreen(this, priority, draft.colors.get(priority),
                            color -> draft.colors.put(priority, color)));
                    }
                    return true;
                }
                draggedIndex = index;
                dragOriginY = itemY;
                dragStartY = click.y();
                currentDragY = click.y();
                return true;
            }
        }
        return super.mouseClicked(click, isOutOfBounds);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        if (click.button() == 0 && draggedIndex >= 0) {
            var viewport = viewport();
            int centerY = (int) (dragOriginY + currentDragY - dragStartY + ITEM_HEIGHT / 2);
            int newIndex = Math.clamp(scrollOffset + Math.floorDiv(centerY - viewport.top(), ITEM_HEIGHT + ITEM_SPACING),
                0, priorities.size() - 1);
            if (newIndex != draggedIndex) {
                MatchPriority item = priorities.remove(draggedIndex);
                priorities.add(newIndex, item);
            }
            draggedIndex = -1;
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (click.button() == 0 && draggingScrollbar) {
            scrollFromScrollbar(click.y());
            return true;
        }
        if (click.button() == 0 && draggedIndex >= 0) {
            currentDragY = click.y();
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    private void scrollFromScrollbar(double mouseY) {
        var viewport = viewport();
        scrollOffset = viewport.clampOffset(ScrollbarRenderer.calculateScrollFromDrag(mouseY, viewport.top(),
            viewport.height(), priorities.size(), viewport.visibleItems()), priorities.size());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (verticalAmount != 0) {
            scrollOffset = viewport().clampOffset(scrollOffset + (verticalAmount > 0 ? -1 : 1), priorities.size());
        }
        return true;
    }
}
