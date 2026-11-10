package schnerry.seymouranalyzer.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import schnerry.seymouranalyzer.util.SkyBlockProfileTracker;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

final class ProfileDropdown {
    private int scrollOffset;
    private List<String> previousOptions = List.of();

    void reset() { scrollOffset = 0; }

    private List<String> options() {
        List<String> options = SkyBlockProfileTracker.getProfileOptions();
        if (!previousOptions.equals(options)) {
            reset();
            previousOptions = List.copyOf(options);
        }
        return options;
    }

    private Layout layout(int screenWidth, int screenHeight, int x, int y, int width,
                                          int selectorHeight, int optionCount) {
        Layout layout = Layout.of(screenWidth, screenHeight, x, y, width,
            selectorHeight, optionCount, scrollOffset);
        scrollOffset = layout.firstIndex();
        return layout;
    }

    void scroll(double amount, int screenWidth, int screenHeight, int x, int y, int width, int selectorHeight) {
        List<String> options = options();
        Layout layout = layout(screenWidth, screenHeight, x, y, width, selectorHeight, options.size());
        int delta = amount > 0 ? -1 : amount < 0 ? 1 : 0;
        scrollOffset = Math.clamp(scrollOffset + delta, 0, Math.max(0, options.size() - layout.visibleCount()));
    }

    List<Button> createOptions(int screenWidth, int screenHeight, int x, int y, int width, int selectorHeight,
                               String selectedProfileId, Consumer<String> onSelect) {
        List<String> profileOptions = options();
        Layout layout = layout(screenWidth, screenHeight, x, y, width, selectorHeight, profileOptions.size());
        List<Button> options = new ArrayList<>();
        for (int row = 0; row < layout.visibleCount(); row++) {
            String profileId = profileOptions.get(layout.firstIndex() + row);
            String label = SkyBlockProfileTracker.getProfileLabel(profileId);
            if (profileId.equals(selectedProfileId)) label = "\u00a7a" + label;
            options.add(Button.builder(Component.literal(label), button -> onSelect.accept(profileId))
                .bounds(layout.x(), layout.optionsY() + row * Layout.OPTION_HEIGHT,
                    layout.width(), Layout.OPTION_HEIGHT)
                .build());
        }
        return options;
    }

    void renderModal(GuiGraphicsExtractor graphics, Font font, int screenWidth, int screenHeight,
                     int x, int y, int width, int selectorHeight, String selectedProfileId) {
        List<String> options = options();
        Layout layout = layout(screenWidth, screenHeight, x, y, width, selectorHeight, options.size());
        graphics.fill(0, 0, screenWidth, screenHeight, 0x90000000);
        drawButton(graphics, font, layout.x(), layout.y(), layout.width(), layout.selectorHeight(),
            "Profile: " + SkyBlockProfileTracker.getProfileLabel(selectedProfileId), false);
        for (int row = 0; row < layout.visibleCount(); row++) {
            String profileId = options.get(layout.firstIndex() + row);
            drawButton(graphics, font, layout.x(), layout.optionsY() + row * Layout.OPTION_HEIGHT,
                layout.width(), Layout.OPTION_HEIGHT,
                SkyBlockProfileTracker.getProfileLabel(profileId), profileId.equals(selectedProfileId));
        }
        if (options.size() > layout.visibleCount() && layout.visibleCount() > 0) {
            int trackHeight = layout.visibleCount() * Layout.OPTION_HEIGHT;
            int thumbHeight = Math.max(8, trackHeight * layout.visibleCount() / options.size());
            int thumbY = layout.optionsY() + (trackHeight - thumbHeight) * scrollOffset
                / (options.size() - layout.visibleCount());
            graphics.fill(layout.x() + layout.width() - 4, layout.optionsY(),
                layout.x() + layout.width() - 1, layout.optionsY() + trackHeight, 0xFF202020);
            graphics.fill(layout.x() + layout.width() - 4, thumbY,
                layout.x() + layout.width() - 1, thumbY + thumbHeight, 0xFFAAAAAA);
        }
    }

    Optional<String> getSelectedOption(double mouseX, double mouseY, int screenWidth, int screenHeight,
                                       int x, int y, int width, int selectorHeight) {
        List<String> options = options();
        Layout layout = layout(screenWidth, screenHeight, x, y, width, selectorHeight, options.size());
        int index = layout.indexAt(mouseX, mouseY);
        return index < 0 ? Optional.empty() : Optional.of(options.get(index));
    }

    private static void drawButton(GuiGraphicsExtractor graphics, Font font, int x, int y, int width,
                                   int height, String label, boolean selected) {
        graphics.fill(x, y, x + width, y + height, 0xFF808080);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xFF303030);
        String visibleLabel = label;
        if (font.width(visibleLabel) > width - 12) {
            int end = visibleLabel.length();
            while (end > 0 && font.width(visibleLabel.substring(0, end) + "…") > width - 12) end--;
            visibleLabel = visibleLabel.substring(0, end) + "…";
        }
        graphics.centeredText(font, selected ? "\u00a7a" + visibleLabel : visibleLabel, x + width / 2,
            y + (height - font.lineHeight) / 2, 0xFFFFFFFF);
    }

    record Layout(int x, int y, int width, int selectorHeight,
                                 int visibleCount, int firstIndex, int totalCount) {
        static final int OPTION_HEIGHT = 20;

        static Layout of(int screenWidth, int screenHeight, int x, int y, int width,
                                        int selectorHeight, int totalCount, int scrollOffset) {
            int margin = 4;
            int boundedWidth = Math.min(width, Math.max(0, screenWidth - margin * 2));
            int boundedX = Math.clamp(x, 0, Math.max(0, screenWidth - boundedWidth - margin));
            int boundedSelectorHeight = Math.min(selectorHeight, Math.max(0, screenHeight - margin * 2));
            int rowSpace = totalCount > 0 ? OPTION_HEIGHT : 0;
            int boundedY = Math.clamp(y, 0,
                Math.max(0, screenHeight - margin - boundedSelectorHeight - rowSpace));
            int visibleCount = Math.min(totalCount,
                Math.max(0, (screenHeight - margin - boundedY - boundedSelectorHeight) / OPTION_HEIGHT));
            int firstIndex = Math.clamp(scrollOffset, 0, Math.max(0, totalCount - visibleCount));
            return new Layout(boundedX, boundedY, boundedWidth, boundedSelectorHeight,
                visibleCount, firstIndex, totalCount);
        }

        int optionsY() { return y + selectorHeight; }

        int indexAt(double mouseX, double mouseY) {
            if (mouseX < x || mouseX >= x + width || mouseY < optionsY()
                    || mouseY >= optionsY() + visibleCount * OPTION_HEIGHT) return -1;
            return firstIndex + (int) ((mouseY - optionsY()) / OPTION_HEIGHT);
        }
    }
}
