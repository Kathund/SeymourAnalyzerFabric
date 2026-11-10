package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class ScrollbarRendererTest {
    @ParameterizedTest
    @ValueSource(ints = {360, 540, 720})
    void finalRowIsReachableAndInsideTheViewport(int height) {
        for (int rowHeight : new int[]{20, 32, 92}) {
            var viewport = ScrollbarRenderer.viewport(height, 90, 35, rowHeight);
            int total = 37;
            int offset = 0;
            for (int step = 0; step < total; step++) offset = viewport.clampOffset(offset + 1, total);
            assertEquals(total - viewport.visibleItems(), offset);
            int finalY = viewport.rowY(total - 1, offset);
            assertTrue(finalY + rowHeight <= viewport.bottom());
            assertEquals(total - 1, viewport.indexAt(finalY + rowHeight / 2.0, offset, total));
            assertEquals(-1, viewport.indexAt(viewport.top() - 0.1, offset, total));
            assertEquals(-1, viewport.indexAt(viewport.top() + viewport.visibleItems() * rowHeight, offset, total));
            assertEquals(offset, ScrollbarRenderer.calculateScrollFromDrag(viewport.bottom(), viewport.top(),
                viewport.height(), total, viewport.visibleItems()));
            assertEquals(0, ScrollbarRenderer.calculateScrollFromDrag(viewport.top(), viewport.top(),
                viewport.height(), total, viewport.visibleItems()));
        }
    }

    @Test
    void exactRowBoundaryTargetsTheNextRow() {
        var viewport = ScrollbarRenderer.viewport(360, 75, 35, 20);
        assertEquals(3, viewport.indexAt(75, 3, 50));
        assertEquals(4, viewport.indexAt(95, 3, 50));
        assertEquals(-1, viewport.indexAt(75 + 20, 0, 1));
    }

    @Test
    void emptyOrTooShortViewportsHaveNoRowsAndNoScroll() {
        var viewport = ScrollbarRenderer.viewport(50, 75, 35, 20);
        assertEquals(0, viewport.height());
        assertEquals(0, viewport.visibleItems());
        assertEquals(0, viewport.clampOffset(12, 100));
        assertEquals(-1, viewport.indexAt(75, 0, 100));
        assertEquals(0, ScrollbarRenderer.calculateScrollFromDrag(75, 75, 0, 100, 0));
        assertEquals(0, ScrollbarRenderer.calculateScrollFromDrag(500, 75, 100, 2, 5));
        assertFalse(ScrollbarRenderer.isMouseOverScrollbar(5, 75, 5, 75, 0));
        assertThrows(IllegalArgumentException.class, () -> ScrollbarRenderer.viewport(360, 75, 35, 0));
    }
}
