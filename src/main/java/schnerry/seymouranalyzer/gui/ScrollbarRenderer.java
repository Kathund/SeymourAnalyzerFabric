package schnerry.seymouranalyzer.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Utility class for rendering scrollbars in GUI screens
 */
public class ScrollbarRenderer {

    public static Viewport viewport(int screenHeight, int top, int bottomPadding, int rowHeight) {
        if (rowHeight <= 0) throw new IllegalArgumentException("Row height must be positive");
        return new Viewport(top, Math.max(top, screenHeight - bottomPadding), rowHeight);
    }

    public record Viewport(int top, int bottom, int rowHeight) {
        public int height() { return bottom - top; }
        public int visibleItems() { return height() / rowHeight; }
        public int maxScroll(int total) { return visibleItems() == 0 ? 0 : Math.max(0, total - visibleItems()); }
        public int clampOffset(int offset, int total) { return Math.clamp(offset, 0, maxScroll(total)); }
        public int rowY(int index, int offset) { return top + (index - offset) * rowHeight; }
        public int indexAt(double mouseY, int offset, int total) {
            if (mouseY < top || mouseY >= top + visibleItems() * rowHeight) return -1;
            int index = offset + (int) ((mouseY - top) / rowHeight);
            return index < total ? index : -1;
        }
    }

    /**
     * Renders a vertical scrollbar on the right side of a content area
     *
     * @param guiGraphics The draw guiGraphics
     * @param x X position of the scrollbar
     * @param y Y position of the scrollbar
     * @param height Height of the scrollbar area
     * @param scrollOffset Current scroll position (0-based index)
     * @param totalItems Total number of items
     * @param visibleItems Number of visible items at once
     */
    public static void renderVerticalScrollbar(GuiGraphicsExtractor guiGraphics, int x, int y, int height,
                                               int scrollOffset, int totalItems, int visibleItems) {
        if (height <= 0 || visibleItems <= 0 || totalItems <= visibleItems) {
            // No need for scrollbar
            return;
        }

        int scrollbarWidth = 6;
        int scrollbarX = x;

        // Draw scrollbar track (darker gray)
        guiGraphics.fill(scrollbarX, y, scrollbarX + scrollbarWidth, y + height, 0x80404040);

        // Calculate thumb size and position
        float thumbHeightRatio = (float) visibleItems / totalItems;
        int thumbHeight = Math.min(height, Math.max(20, (int) (height * thumbHeightRatio)));

        float scrollRatio = (float) Math.clamp(scrollOffset, 0, totalItems - visibleItems) / (totalItems - visibleItems);
        int thumbY = y + (int) ((height - thumbHeight) * scrollRatio);

        // Draw scrollbar thumb (lighter gray with slight hover effect)
        guiGraphics.fill(scrollbarX, thumbY, scrollbarX + scrollbarWidth, thumbY + thumbHeight, 0xFF909090);

        // Add a highlight on the left edge of thumb for 3D effect
        guiGraphics.fill(scrollbarX, thumbY, scrollbarX + 1, thumbY + thumbHeight, 0xFFB0B0B0);
    }

    /**
     * Renders a vertical scrollbar with custom colors
     *
     * @param guiGraphics The draw guiGraphics
     * @param x X position of the scrollbar
     * @param y Y position of the scrollbar
     * @param height Height of the scrollbar area
     * @param scrollOffset Current scroll position (0-based index)
     * @param totalItems Total number of items
     * @param visibleItems Number of visible items at once
     * @param trackColor Color of the scrollbar track
     * @param thumbColor Color of the scrollbar thumb
     */
    public static void renderVerticalScrollbar(GuiGraphicsExtractor guiGraphics, int x, int y, int height,
                                               int scrollOffset, int totalItems, int visibleItems,
                                               int trackColor, int thumbColor) {
        if (height <= 0 || visibleItems <= 0 || totalItems <= visibleItems) {
            return;
        }

        int scrollbarWidth = 6;
        int scrollbarX = x;

        // Draw scrollbar track
        guiGraphics.fill(scrollbarX, y, scrollbarX + scrollbarWidth, y + height, trackColor);

        // Calculate thumb size and position
        float thumbHeightRatio = (float) visibleItems / totalItems;
        int thumbHeight = Math.min(height, Math.max(20, (int) (height * thumbHeightRatio)));

        float scrollRatio = (float) Math.clamp(scrollOffset, 0, totalItems - visibleItems) / (totalItems - visibleItems);
        int thumbY = y + (int) ((height - thumbHeight) * scrollRatio);

        // Draw scrollbar thumb
        guiGraphics.fill(scrollbarX, thumbY, scrollbarX + scrollbarWidth, thumbY + thumbHeight, thumbColor);
    }

    /**
     * Checks if the mouse is hovering over a scrollbar
     *
     * @param mouseX Mouse X position
     * @param mouseY Mouse Y position
     * @param scrollbarX Scrollbar X position
     * @param scrollbarY Scrollbar Y position
     * @param scrollbarHeight Scrollbar height
     * @return true if mouse is over the scrollbar
     */
    public static boolean isMouseOverScrollbar(double mouseX, double mouseY, int scrollbarX,
                                               int scrollbarY, int scrollbarHeight) {
        int scrollbarWidth = 6;
        return scrollbarHeight > 0 && mouseX >= scrollbarX && mouseX <= scrollbarX + scrollbarWidth &&
               mouseY >= scrollbarY && mouseY <= scrollbarY + scrollbarHeight;
    }

    /**
     * Handles scrollbar dragging to calculate new scroll offset
     *
     * @param mouseY Current mouse Y position
     * @param scrollbarY Scrollbar Y position
     * @param scrollbarHeight Scrollbar height
     * @param totalItems Total number of items
     * @param visibleItems Number of visible items at once
     * @return New scroll offset
     */
    public static int calculateScrollFromDrag(double mouseY, int scrollbarY, int scrollbarHeight,
                                             int totalItems, int visibleItems) {
        if (scrollbarHeight <= 0 || visibleItems <= 0 || totalItems <= visibleItems) {
            return 0;
        }

        float thumbHeightRatio = (float) visibleItems / totalItems;
        int thumbHeight = Math.min(scrollbarHeight, Math.max(20, (int) (scrollbarHeight * thumbHeightRatio)));

        // Calculate where the mouse is relative to the scrollbar
        float relativeY = (float) (mouseY - scrollbarY - thumbHeight / 2.0);
        float scrollableHeight = scrollbarHeight - thumbHeight;

        if (scrollableHeight <= 0) return mouseY < scrollbarY + scrollbarHeight / 2.0 ? 0 : totalItems - visibleItems;
        float scrollRatio = Math.clamp(relativeY / scrollableHeight, 0, 1);
        int maxScroll = totalItems - visibleItems;

        return (int) (scrollRatio * maxScroll);
    }
}

