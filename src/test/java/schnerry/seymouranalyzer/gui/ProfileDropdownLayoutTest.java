package schnerry.seymouranalyzer.gui;

import schnerry.seymouranalyzer.gui.ProfileDropdown.Layout;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileDropdownLayoutTest {
    @Test
    void keepsShortListsFullyVisibleWithoutScrollOffset() {
        Layout layout = Layout.of(480, 240, 20, 10, 145, 20, 3, 100);

        assertEquals(3, layout.visibleCount());
        assertEquals(0, layout.firstIndex());
        assertEquals(0, layout.indexAt(21, 30));
        assertEquals(2, layout.indexAt(21, 89));
        assertEquals(-1, layout.indexAt(21, 90));
    }

    @Test
    void exposesLastProfileThroughTheLastVisibleRow() {
        Layout layout = Layout.of(480, 240, 280, 10, 145, 20, 100, 1000);

        assertEquals(10, layout.visibleCount());
        assertEquals(90, layout.firstIndex());
        assertEquals(90, layout.indexAt(281, 30));
        assertEquals(99, layout.indexAt(281, 229));
        assertEquals(-1, layout.indexAt(281, 230));
        assertEquals(-1, layout.indexAt(425, 30));
        assertTrue(layout.optionsY() + layout.visibleCount() * Layout.OPTION_HEIGHT <= 236);
    }

    @Test
    void keepsDropdownInsideScreenWhenSelectorWouldOverflow() {
        Layout layout = Layout.of(200, 120, 280, 110, 145, 25, 100, 0);

        assertTrue(layout.x() >= 0);
        assertTrue(layout.x() + layout.width() <= 196);
        assertTrue(layout.visibleCount() >= 1);
        assertTrue(layout.optionsY() + layout.visibleCount() * Layout.OPTION_HEIGHT <= 116);
    }

    @Test
    void clampsScrollAfterProfileRemovalAndResize() {
        Layout removedProfiles = Layout.of(480, 240, 20, 10, 145, 20, 4, 90);
        assertEquals(0, removedProfiles.firstIndex());

        Layout resized = Layout.of(480, 100, 20, 10, 145, 20, 100, 99);
        assertEquals(3, resized.visibleCount());
        assertEquals(97, resized.firstIndex());
        assertEquals(99, resized.indexAt(21, 89));
    }

    @Test
    void ignoresClicksWhenNoRowFits() {
        Layout layout = Layout.of(12, 12, 20, 10, 145, 20, 100, 10);

        assertEquals(0, layout.visibleCount());
        assertEquals(-1, layout.indexAt(1, 1));
    }
}
