package schnerry.seymouranalyzer.gambling;

import schnerry.seymouranalyzer.gambling.GamblingScreen.Layout;

import org.junit.jupiter.api.Test;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GamblingScreenLayoutTest {
    @Test
    void bundledSeymourSkinFitsThePortraitTextureCoordinates() throws Exception {
        try (var stream = getClass().getResourceAsStream("/assets/seymouranalyzer/textures/gui/seymour.png")) {
            org.junit.jupiter.api.Assertions.assertNotNull(stream);
            var skin = ImageIO.read(stream);
            assertEquals(64, skin.getWidth());
            assertEquals(32, skin.getHeight());
            assertTrue((skin.getRGB(12, 12) >>> 24) > 0);
        }
    }

    @Test
    void visitorCountdownFollowsTheIntroTimingAndStopsAtZero() {
        assertEquals(2, GamblingScreen.visitorCountdown(-100));
        assertEquals(2, GamblingScreen.visitorCountdown(0));
        assertEquals(2, GamblingScreen.visitorCountdown(749));
        assertEquals(1, GamblingScreen.visitorCountdown(750));
        assertEquals(1, GamblingScreen.visitorCountdown(1499));
        assertEquals(0, GamblingScreen.visitorCountdown(1500));
        assertEquals(0, GamblingScreen.visitorCountdown(Long.MAX_VALUE));
    }

    @Test
    void fitsTheReelInspectionAndButtonsAtStandardGuiScale() {
        Layout layout = Layout.of(640, 360, 78, 3);

        assertEquals(560, layout.width());
        assertEquals(78, layout.tickerHeight());
        assertEquals(0, layout.maxScroll());
        assertTrue(layout.tickerTop() - 10 >= layout.headerY() + 26 + 8);
        assertTrue(layout.x() >= 0);
        assertTrue(layout.x() + layout.width() <= 640);
        assertTrue(layout.inspectionTop() + layout.inspectionHeight() < layout.buttonsY());
        assertTrue(layout.buttonsY() + 20 <= 360);
    }

    @Test
    void keepsEveryResultDetailReachableOnShortScreens() {
        Layout layout = Layout.of(320, 240, 78, 3);

        assertTrue(layout.compact());
        assertTrue(layout.maxScroll() > 0);
        assertEquals(layout.contentHeight() - layout.inspectionHeight(), layout.clampScroll(Integer.MAX_VALUE));
        assertTrue(layout.buttonsY() + 20 <= 240);
        assertEquals(0, layout.clampScroll(-20));
    }

    @Test
    void clampsInspectionScrollAfterResizingToALargerWindow() {
        Layout small = Layout.of(320, 240, 78, 3);
        Layout large = Layout.of(960, 540, 78, 3);

        assertTrue(small.maxScroll() > 0);
        assertEquals(0, large.clampScroll(small.maxScroll()));
        assertTrue(large.buttonsY() + 20 <= 540);
    }
}
