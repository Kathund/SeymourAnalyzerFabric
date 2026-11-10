package schnerry.seymouranalyzer.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.config.ClothConfig;
import schnerry.seymouranalyzer.data.ArmorPiece;
import schnerry.seymouranalyzer.data.CollectionManager;
import schnerry.seymouranalyzer.data.BestSetCalculator;
import schnerry.seymouranalyzer.data.CollectionFingerprint;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.PieceTypeUtil;
import schnerry.seymouranalyzer.util.SkyBlockProfileTracker;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Best matching sets with greedy UUID-disjoint selection. */
public class BestSetsScreen extends ModScreen {
    private List<ArmorSet> bestSets = new ArrayList<>();
    private boolean isCalculating = false;
    private volatile int calculationProgress = 0;
    private volatile long calculationVersion;
    private int scrollOffset = 0;
    private boolean draggingScrollbar;
    private ContextMenu contextMenu = null;
    private String selectedProfileId = SkyBlockProfileTracker.ALL_PROFILES;
    private boolean profileDropdownOpen;
    private final ProfileDropdown profileDropdown = new ProfileDropdown();
    private boolean profileSelected;
    private boolean hasCalculated;
    private boolean threePieceMode;
    private boolean sortByAbsolute;

    private record CachedSets(List<ArmorSet> sets, String collectionFingerprint, long timestamp,
                              boolean underDeltaTwoOnly, String profileId, boolean threePieceMode) {}
    private static volatile CachedSets cachedBestSets;

    private static final double MAX_DELTA_E = 5.0;
    private static final int ROW_HEIGHT = 92;
    private static final int START_Y = 90;
    private static final long CACHE_VALIDITY_MS = 300000; // 5 minutes

    public BestSetsScreen(Screen parent) {
        super(Component.literal("Best Matching Sets"), parent);

        // Load from cache if valid
        String currentFingerprint = CollectionFingerprint.of(CollectionManager.getInstance().getCollection().values());
        long currentTime = System.currentTimeMillis();
        CachedSets cached = cachedBestSets;

        if (cached != null &&
            Objects.equals(cached.collectionFingerprint(), currentFingerprint) &&
            (cached.threePieceMode() || cached.underDeltaTwoOnly() == ClothConfig.getInstance().isBestSetsUnderDeltaTwoOnly()) &&
            Objects.equals(cached.profileId(), selectedProfileId) &&
            (currentTime - cached.timestamp()) < CACHE_VALIDITY_MS) {
            threePieceMode = cached.threePieceMode();
            bestSets = new ArrayList<>(cached.sets());
            sortSets(bestSets, sortByAbsolute);
            SeymourAnalyzer.LOGGER.info("[Best Sets] Loaded {} sets from cache", bestSets.size());
        }
    }

    private ScrollbarRenderer.Viewport viewport() {
        return ScrollbarRenderer.viewport(this.height, START_Y, 30, ROW_HEIGHT);
    }

    @Override
    protected void init() {
        super.init();

        // Calculate button - updates text based on isCalculating state
        Button calculateButton = Button.builder(
            Component.literal(!profileSelected ? "§7Select Profile First"
                : isCalculating ? "§7Calculating..." : "§aCalculate Best Sets"),
            button -> {
                if (profileSelected && !isCalculating) {
                    calculateBestSets(false);
                }
            })
            .bounds(this.width / 2 - 155, 40, 150, 25)
            .build();
        calculateButton.active = profileSelected && !isCalculating;
        this.addRenderableWidget(calculateButton);
        Button threePieceButton = Button.builder(Component.literal("Calculate 3/4 Sets"),
                button -> calculateBestSets(true))
            .bounds(this.width / 2 + 5, 40, 150, 25).build();
        threePieceButton.active = profileSelected && !isCalculating;
        this.addRenderableWidget(threePieceButton);
        Button sortButton = Button.builder(Component.literal(sortByAbsolute ? "Sort: Abs ↑" : "Sort: ΔE ↑"), button -> {
            sortByAbsolute = !sortByAbsolute;
            sortSets(bestSets, sortByAbsolute);
            scrollOffset = 0;
            contextMenu = null;
            rebuildWidgets();
        }).bounds(this.width - 130, 40, 110, 25).build();
        sortButton.active = !isCalculating && !bestSets.isEmpty();
        this.addRenderableWidget(sortButton);

        Button profileSelector = Button.builder(
            Component.literal("Profile: " + SkyBlockProfileTracker.getProfileLabel(selectedProfileId)),
            button -> {
                profileDropdownOpen = !profileDropdownOpen;
                if (profileDropdownOpen) profileDropdown.reset();
                this.rebuildWidgets();
            })
            .bounds(20, 40, 145, 25)
            .build();
        this.addRenderableWidget(profileSelector);
        if (profileDropdownOpen) {
            for (Button option : profileDropdown.createOptions(this.width, this.height, 20, 40, 145, 25, selectedProfileId, profileId -> {
                cancelCalculation();
                selectedProfileId = profileId;
                profileDropdownOpen = false;
                profileSelected = true;
                bestSets.clear();
                scrollOffset = 0;
                hasCalculated = false;
                this.rebuildWidgets();
            })) {
                this.addRenderableWidget(option);
            }
        }
    }

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float delta) {
        // Title
        String title = "§l§nBest Matching Sets";
        int titleWidth = this.font.width(title);
        guiGraphics.text(this.font, title, this.width / 2 - titleWidth / 2, 10, 0xFFFFFFFF);

        boolean underDeltaTwoOnly = ClothConfig.getInstance().isBestSetsUnderDeltaTwoOnly();
        String modeText = threePieceMode ? "§aMode: Top 200 three-piece sets (all combinations)" : underDeltaTwoOnly
            ? "§aMode: Average ΔE < 2.0"
            : "§7Mode: Top 100 sets";
        int modeWidth = this.font.width(modeText);
        guiGraphics.text(this.font, modeText, this.width / 2 - modeWidth / 2, 24, 0xFFFFFFFF);

        // Progress bar
        if (isCalculating && calculationProgress > 0) {
            int progressBarX = this.width / 2 - 100;
            int progressBarY = 70;
            int progressBarWidth = 200;
            int progressBarHeight = 8;

            // Background
            guiGraphics.fill(progressBarX, progressBarY, progressBarX + progressBarWidth, progressBarY + progressBarHeight, 0xFF282828);

            // Progress fill
            int fillWidth = (progressBarWidth * calculationProgress) / 100;
            guiGraphics.fill(progressBarX, progressBarY, progressBarX + fillWidth, progressBarY + progressBarHeight, 0xFF00C800);

            // Border
            guiGraphics.fill(progressBarX - 1, progressBarY - 1, progressBarX + progressBarWidth + 1, progressBarY, 0xFFFFFFFF);
            guiGraphics.fill(progressBarX - 1, progressBarY + progressBarHeight, progressBarX + progressBarWidth + 1, progressBarY + progressBarHeight + 1, 0xFFFFFFFF);
            guiGraphics.fill(progressBarX - 1, progressBarY, progressBarX, progressBarY + progressBarHeight, 0xFFFFFFFF);
            guiGraphics.fill(progressBarX + progressBarWidth, progressBarY, progressBarX + progressBarWidth + 1, progressBarY + progressBarHeight, 0xFFFFFFFF);

            // Percentage
            String percentText = "§e" + calculationProgress + "%";
            int percentWidth = this.font.width(percentText);
            guiGraphics.text(this.font, percentText, progressBarX + (progressBarWidth - percentWidth) / 2, progressBarY + 10, 0xFFFFFFFF);
        }

        // Draw sets or instructions
        if (bestSets.isEmpty() && !isCalculating) {
            if (hasCalculated) {
                String noSetsMessage = "§7No optimal sets found for the selected profile";
                guiGraphics.text(this.font, noSetsMessage, this.width / 2 - this.font.width(noSetsMessage) / 2,
                    110, 0xFF888888);
            } else {
                String line1 = "§7Click button to calculate best matching sets";
                String line2 = "§7Find full or 3/4 sets with lowest color difference";
                String line3 = "§7Each piece is used only ONCE across all sets";

                guiGraphics.text(this.font, line1, this.width / 2 - this.font.width(line1) / 2, 100, 0xFF888888);
                guiGraphics.text(this.font, line2, this.width / 2 - this.font.width(line2) / 2, 115, 0xFF888888);
                guiGraphics.text(this.font, line3, this.width / 2 - this.font.width(line3) / 2, 130, 0xFF888888);
            }
        } else if (!bestSets.isEmpty()) {
            String setsInfo = !threePieceMode && underDeltaTwoOnly
                ? "§7" + bestSets.size() + " sets with average ΔE < 2.0 - Each piece used once"
                : "§7Top " + bestSets.size() + " sets (ΔE ≤ " + MAX_DELTA_E + ") - Each piece used once";
            guiGraphics.text(this.font, setsInfo, 20, START_Y - 10, 0xFF888888);

            // Draw visible sets
            scrollOffset = viewport().clampOffset(scrollOffset, bestSets.size());
            int maxVisible = viewport().visibleItems();
            int visibleCount = Math.min(maxVisible, bestSets.size() - scrollOffset);

            for (int i = 0; i < visibleCount; i++) {
                ArmorSet set = bestSets.get(scrollOffset + i);
                int rowY = viewport().rowY(scrollOffset + i, scrollOffset);
                drawSetRow(guiGraphics, set, rowY, scrollOffset + i + 1);
            }

            // Scroll info
            if (maxVisible > 0 && bestSets.size() > maxVisible) {
                String scrollText = "§7(" + (scrollOffset + 1) + "-" + Math.min(scrollOffset + maxVisible, bestSets.size()) +
                                   " of " + bestSets.size() + ") §eScroll for more";
                guiGraphics.text(this.font, scrollText, 20, this.height - 20, 0xFF888888);
                ScrollbarRenderer.renderVerticalScrollbar(guiGraphics, this.width - 15, viewport().top(),
                    viewport().height(), scrollOffset, bestSets.size(), maxVisible);
            }
        }

        // Draw context menu
        if (contextMenu != null) {
            drawContextMenu(guiGraphics, mouseX, mouseY);
        }

        super.render(guiGraphics, mouseX, mouseY, delta);
        if (profileDropdownOpen) {
            profileDropdown.renderModal(guiGraphics, this.font, this.width, this.height, 20, 40, 145, 25, selectedProfileId);
        }
    }

    private void drawSetRow(GuiGraphicsExtractor guiGraphics, ArmorSet set, int rowY, int rank) {
        // Rank
        guiGraphics.text(this.font, "§e#" + rank, 20, rowY, 0xFFFFFFFF);

        // Color squares (2x2 grid)
        int boxX = 20;
        int boxY = rowY + 15;
        int boxSize = 24;

        drawPieceSwatch(guiGraphics, set.helmet, boxX, boxY, boxSize);
        drawPieceSwatch(guiGraphics, set.chestplate, boxX + boxSize, boxY, boxSize);
        drawPieceSwatch(guiGraphics, set.leggings, boxX, boxY + boxSize, boxSize);
        drawPieceSwatch(guiGraphics, set.boots, boxX + boxSize, boxY + boxSize, boxSize);

        // Border around 2x2 grid
        int totalBoxSize = boxSize * 2;
        guiGraphics.fill(boxX - 1, boxY - 1, boxX + totalBoxSize + 1, boxY, 0xFFFFFFFF);
        guiGraphics.fill(boxX - 1, boxY + totalBoxSize, boxX + totalBoxSize + 1, boxY + totalBoxSize + 1, 0xFFFFFFFF);
        guiGraphics.fill(boxX - 1, boxY, boxX, boxY + totalBoxSize, 0xFFFFFFFF);
        guiGraphics.fill(boxX + totalBoxSize, boxY, boxX + totalBoxSize + 1, boxY + totalBoxSize, 0xFFFFFFFF);

        // Labels on boxes
        guiGraphics.text(this.font, "§8H", boxX + 3, boxY + 5, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§8C", boxX + boxSize + 3, boxY + 5, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§8L", boxX + 3, boxY + boxSize + 5, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§8B", boxX + boxSize + 3, boxY + boxSize + 5, 0xFFFFFFFF);

        drawPieceInfo(guiGraphics, "Helmet", set.helmet, 80, rowY);
        drawPieceInfo(guiGraphics, "Chest", set.chestplate, 80, rowY + 24);
        drawPieceInfo(guiGraphics, "Legs", set.leggings, 420, rowY);
        drawPieceInfo(guiGraphics, "Boots", set.boots, 420, rowY + 24);

        // Statistics (right side)
        String avgColor = set.avgDeltaE <= 1.0 ? "§a" : (set.avgDeltaE <= 2.0 ? "§e" : "§6");
        guiGraphics.text(this.font, "§7Avg ΔE: " + avgColor + String.format("%.2f", set.avgDeltaE), 770, rowY, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§7Avg Abs: §f" + String.format("%.2f", set.avgAbsoluteDistance), 770, rowY + 12, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§7W/o worst: §b" + String.format("%.2f", set.avgWithout1), 770, rowY + 24, 0xFFFFFFFF);
        guiGraphics.text(this.font, Double.isNaN(set.avgWithout2) ? "§7Three distinct armor types" : "§7W/o worst 2: §d" + String.format("%.2f", set.avgWithout2), 770, rowY + 36, 0xFFFFFFFF);
        guiGraphics.text(this.font, "§7Worst: §c" + set.worstPieceType, 770, rowY + 48, 0xFFFFFFFF);

        // Average hex swatches
        ColorMath.RGB avgRgb = ColorMath.hexToRgb(set.avgHex);
        ColorMath.RGB top3Rgb = ColorMath.hexToRgb(set.top3AvgHex);
        int swatchSize = 8;
        int swatchX = 770;
        int avgSwatchY = rowY + 62;
        int top3SwatchY = rowY + 74;

        // All 4 avg hex
        guiGraphics.fill(swatchX, avgSwatchY, swatchX + swatchSize, avgSwatchY + swatchSize,
            0xFF000000 | (avgRgb.r() << 16) | (avgRgb.g() << 8) | avgRgb.b());
        guiGraphics.text(this.font, "§7Avg: §f#" + set.avgHex, swatchX + swatchSize + 3, avgSwatchY, 0xFFFFFFFF);

        // Top 3 avg hex
        guiGraphics.fill(swatchX, top3SwatchY, swatchX + swatchSize, top3SwatchY + swatchSize,
            0xFF000000 | (top3Rgb.r() << 16) | (top3Rgb.g() << 8) | top3Rgb.b());
        guiGraphics.text(this.font, (threePieceMode ? "§7Set: §f#" : "§7Top3: §f#") + set.top3AvgHex, swatchX + swatchSize + 3, top3SwatchY, 0xFFFFFFFF);

        // Separator line
        guiGraphics.fill(20, rowY + 87, this.width - 40, rowY + 88, 0xFF3C3C3C);
    }

    private void drawPieceSwatch(GuiGraphicsExtractor graphics, ArmorPiece piece, int x, int y, int size) {
        int color = piece == null ? 0xFF282828 : 0xFF000000 | Integer.parseInt(piece.getHexcode(), 16);
        graphics.fill(x, y, x + size, y + size, color);
    }

    private void drawPieceInfo(GuiGraphicsExtractor graphics, String label, ArmorPiece piece, int x, int y) {
        graphics.text(font, "§7" + label + ": " + (piece == null ? "§8Ignored" : "§f" + piece.getPieceName()), x, y, 0xFFFFFFFF);
        if (piece != null) graphics.text(font, "§8  #" + piece.getHexcode().toUpperCase(), x, y + 12, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean isOutOfBounds) {
        double mouseX = click.x();
        double mouseY = click.y();
        int button = click.button();

        if (profileDropdownOpen) {
            if (button == 0) {
                profileDropdown.getSelectedOption(mouseX, mouseY, this.width, this.height, 20, 40, 145, 25).ifPresent(profileId -> {
                    cancelCalculation();
                    selectedProfileId = profileId;
                    profileSelected = true;
                    bestSets.clear();
                    scrollOffset = 0;
                    hasCalculated = false;
                });
            }
            profileDropdownOpen = false;
            this.rebuildWidgets();
            return true;
        }

        if (button == 0 && viewport().maxScroll(bestSets.size()) > 0
            && ScrollbarRenderer.isMouseOverScrollbar(mouseX, mouseY, this.width - 15,
                viewport().top(), viewport().height())) {
            draggingScrollbar = true;
            dragScrollbar(mouseY);
            return true;
        }

        // Handle guiGraphics menu
        if (contextMenu != null) {
            if (button == 0) {
                if (handleContextMenuClick(mouseX, mouseY)) {
                    return true;
                }
                contextMenu = null;
                return true;
            }
        }

        // Right click to show guiGraphics menu for hex codes
        if (button == 1 && !bestSets.isEmpty()) {
            handleHexRightClick(mouseX, mouseY);
            return true;
        }

        return super.mouseClicked(click, isOutOfBounds);
    }

    private void handleHexRightClick(double mouseX, double mouseY) {
        if (viewport().indexAt(mouseY, scrollOffset, bestSets.size()) < 0) return;
        scrollOffset = viewport().clampOffset(scrollOffset, bestSets.size());
        int maxVisible = viewport().visibleItems();
        int visibleCount = Math.min(maxVisible, bestSets.size() - scrollOffset);

        for (int i = 0; i < visibleCount; i++) {
            ArmorSet set = bestSets.get(scrollOffset + i);
            int rowY = viewport().rowY(scrollOffset + i, scrollOffset);

            // Check helmet hex
            if (set.helmet != null && mouseX >= 80 && mouseX <= 230 && mouseY >= rowY + 10 && mouseY <= rowY + 24) {
                showContextMenu(set.helmet.getHexcode(), mouseX, mouseY);
                return;
            }
            // Check chest hex
            if (set.chestplate != null && mouseX >= 80 && mouseX <= 230 && mouseY >= rowY + 34 && mouseY <= rowY + 48) {
                showContextMenu(set.chestplate.getHexcode(), mouseX, mouseY);
                return;
            }
            // Check legs hex
            if (set.leggings != null && mouseX >= 420 && mouseX <= 570 && mouseY >= rowY + 10 && mouseY <= rowY + 24) {
                showContextMenu(set.leggings.getHexcode(), mouseX, mouseY);
                return;
            }
            // Check boots hex
            if (set.boots != null && mouseX >= 420 && mouseX <= 570 && mouseY >= rowY + 34 && mouseY <= rowY + 48) {
                showContextMenu(set.boots.getHexcode(), mouseX, mouseY);
                return;
            }
        }
    }

    private void showContextMenu(String hex, double x, double y) {
        contextMenu = new ContextMenu(hex, (int) x, (int) y);
    }

    private void drawContextMenu(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        int menuWidth = 120;
        int optionHeight = 20;

        // Background
        guiGraphics.fill(contextMenu.x(), contextMenu.y(), contextMenu.x() + menuWidth, contextMenu.y() + optionHeight, 0xF0282828);

        // Border
        guiGraphics.fill(contextMenu.x(), contextMenu.y(), contextMenu.x() + menuWidth, contextMenu.y() + 2, 0xFF646464);
        guiGraphics.fill(contextMenu.x(), contextMenu.y() + optionHeight - 2, contextMenu.x() + menuWidth, contextMenu.y() + optionHeight, 0xFF646464);
        guiGraphics.fill(contextMenu.x(), contextMenu.y(), contextMenu.x() + 2, contextMenu.y() + optionHeight, 0xFF646464);
        guiGraphics.fill(contextMenu.x() + menuWidth - 2, contextMenu.y(), contextMenu.x() + menuWidth, contextMenu.y() + optionHeight, 0xFF646464);

        // Hover highlight
        if (mouseX >= contextMenu.x() && mouseX <= contextMenu.x() + menuWidth &&
            mouseY >= contextMenu.y() && mouseY < contextMenu.y() + optionHeight) {
            guiGraphics.fill(contextMenu.x(), contextMenu.y(), contextMenu.x() + menuWidth, contextMenu.y() + optionHeight, 0xC8505050);
        }

        // Option text
        guiGraphics.text(this.font, "§fFind in Database", contextMenu.x() + 5, contextMenu.y() + 6, 0xFFFFFFFF);
    }

    private boolean handleContextMenuClick(double mouseX, double mouseY) {
        int menuWidth = 120;
        int optionHeight = 20;

        if (mouseX >= contextMenu.x() && mouseX <= contextMenu.x() + menuWidth &&
            mouseY >= contextMenu.y() && mouseY < contextMenu.y() + optionHeight) {
            // Open database with hex search
            DatabaseScreen dbScreen = new DatabaseScreen(this);
            dbScreen.setHexSearch(contextMenu.hex);
            this.minecraft.gui.setScreen(dbScreen);
            return true;
        }

        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (profileDropdownOpen) {
            profileDropdown.scroll(verticalAmount, this.width, this.height, 20, 40, 145, 25);
            this.rebuildWidgets();
            return true;
        }
        scrollOffset = viewport().clampOffset(scrollOffset, bestSets.size());
        int maxScroll = viewport().maxScroll(bestSets.size());

        if (verticalAmount > 0) {
            scrollOffset = Math.max(0, scrollOffset - 1);
        } else if (verticalAmount < 0) {
            scrollOffset = Math.min(maxScroll, scrollOffset + 1);
        }

        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private void dragScrollbar(double mouseY) {
        scrollOffset = ScrollbarRenderer.calculateScrollFromDrag(mouseY, viewport().top(), viewport().height(),
            bestSets.size(), viewport().visibleItems());
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double deltaX, double deltaY) {
        if (profileDropdownOpen) return true;
        if (draggingScrollbar && click.button() == 0) {
            dragScrollbar(click.y());
            return true;
        }
        return super.mouseDragged(click, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (click.button() == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(click);
    }

    private void cancelCalculation() {
        calculationVersion++;
        isCalculating = false;
    }

    @Override
    public void removed() {
        cancelCalculation();
        super.removed();
    }

    private void calculateBestSets(boolean threePiece) {
        threePieceMode = threePiece;
        scrollOffset = 0;
        contextMenu = null;
        String profileId = selectedProfileId;
        boolean underTwo = ClothConfig.getInstance().isBestSetsUnderDeltaTwoOnly();
        CollectionManager manager = CollectionManager.getInstance();
        CollectionManager.Snapshot snapshot = manager.snapshot();
        long version = ++calculationVersion;
        isCalculating = true;
        calculationProgress = 0;
        bestSets.clear();
        hasCalculated = false;
        rebuildWidgets();

        CompletableFuture.runAsync(() -> {
            try {
                List<ArmorPiece> pieces = snapshot.pieces().values().stream()
                    .filter(piece -> SkyBlockProfileTracker.ALL_PROFILES.equals(profileId)
                        || profileId.equals(piece.getProfileId()))
                    .toList();
                java.util.function.IntConsumer progress = value -> {
                    if (calculationVersion == version) calculationProgress = value;
                };
                java.util.function.BooleanSupplier cancelled = () -> calculationVersion != version
                    || manager.getChecklistRevision() != snapshot.checklistRevision();
                List<BestSetCalculator.SetScore> scores = threePiece
                    ? BestSetCalculator.findThreePieceSets(pieces, progress, cancelled)
                    : BestSetCalculator.findSets(pieces, underTwo, progress, cancelled);
                List<ArmorSet> selected = scores.stream().map(score -> toArmorSet(score.pieces())).toList();
                String fingerprint = CollectionFingerprint.of(snapshot.pieces().values());
                minecraft.execute(() -> {
                    if (calculationVersion != version) return;
                    if (manager.getChecklistRevision() == snapshot.checklistRevision()
                        && Objects.equals(selectedProfileId, profileId)
                        && threePieceMode == threePiece
                        && (threePiece || ClothConfig.getInstance().isBestSetsUnderDeltaTwoOnly() == underTwo)) {
                        cachedBestSets = new CachedSets(selected, fingerprint,
                            System.currentTimeMillis(), underTwo, profileId, threePiece);
                        bestSets = new ArrayList<>(selected);
                        sortSets(bestSets, sortByAbsolute);
                        hasCalculated = true;
                    }
                });
            } catch (java.util.concurrent.CancellationException ignored) {
            } catch (Exception exception) {
                SeymourAnalyzer.LOGGER.error("[Best Sets] Calculation failed", exception);
            } finally {
                minecraft.execute(() -> {
                    if (calculationVersion != version) return;
                    isCalculating = false;
                    rebuildWidgets();
                });
            }
        });
    }

    static void sortSets(List<ArmorSet> sets, boolean byAbsolute) {
        Comparator<ArmorSet> byDelta = Comparator.comparingDouble(set -> set.avgDeltaE);
        Comparator<ArmorSet> byAbs = Comparator.comparingDouble(set -> set.avgAbsoluteDistance);
        sets.sort(byAbsolute ? byAbs.thenComparing(byDelta) : byDelta.thenComparing(byAbs));
    }

    static ArmorSet toArmorSet(List<ArmorPiece> pieces) {
        if (pieces.size() == 3) return new ArmorSet(pieces);
        ColorMath.LAB[] labs = pieces.stream().map(piece -> ColorMath.hexToLab(piece.getHexcode()))
            .toArray(ColorMath.LAB[]::new);
        return new ArmorSet(pieces.get(0), pieces.get(1), pieces.get(2), pieces.get(3),
            ColorMath.calculateDeltaEWithLab(labs[0], labs[1]),
            ColorMath.calculateDeltaEWithLab(labs[0], labs[2]),
            ColorMath.calculateDeltaEWithLab(labs[0], labs[3]),
            ColorMath.calculateDeltaEWithLab(labs[1], labs[2]),
            ColorMath.calculateDeltaEWithLab(labs[1], labs[3]),
            ColorMath.calculateDeltaEWithLab(labs[2], labs[3]));
    }

    /**
     * Represents a complete 4-piece armor set with statistics
     */
    static class ArmorSet {
        final ArmorPiece helmet;
        final ArmorPiece chestplate;
        final ArmorPiece leggings;
        final ArmorPiece boots;

        final double avgDeltaE;
        final double avgAbsoluteDistance;
        final double avgWithout1; // Average ΔE without worst piece
        final double avgWithout2; // Average ΔE of best 2 pieces
        final String worstPieceType;

        final String avgHex;      // Average hex of all 4 pieces
        final String top3AvgHex;  // Average hex of best 3 pieces (excluding worst)

        ArmorSet(List<ArmorPiece> pieces) {
            Map<String, ArmorPiece> byType = new HashMap<>();
            for (ArmorPiece piece : pieces) byType.put(PieceTypeUtil.detectPieceType(piece.getPieceName()), piece);
            helmet = byType.get("helmet");
            chestplate = byType.get("chestplate");
            leggings = byType.get("leggings");
            boots = byType.get("boots");
            double deltaSum = 0;
            double absoluteSum = 0;
            double closest = Double.POSITIVE_INFINITY;
            double[] totals = new double[3];
            for (int first = 0; first < 3; first++) for (int second = first + 1; second < 3; second++) {
                double delta = ColorMath.calculateDeltaE(pieces.get(first).getHexcode(), pieces.get(second).getHexcode());
                deltaSum += delta;
                absoluteSum += ColorMath.calculateAbsoluteDistance(pieces.get(first).getHexcode(), pieces.get(second).getHexcode());
                closest = Math.min(closest, delta);
                totals[first] += delta;
                totals[second] += delta;
            }
            avgDeltaE = deltaSum / 3;
            avgAbsoluteDistance = absoluteSum / 3;
            avgWithout1 = closest;
            avgWithout2 = Double.NaN;
            int worst = 0;
            for (int index = 1; index < 3; index++) if (totals[index] > totals[worst]) worst = index;
            worstPieceType = PieceTypeUtil.detectPieceType(pieces.get(worst).getPieceName());
            avgHex = computeAvgHex(pieces.toArray(new ArmorPiece[0]));
            top3AvgHex = avgHex;
        }

        // Constructor with pre-computed deltas
        ArmorSet(ArmorPiece helmet, ArmorPiece chestplate, ArmorPiece leggings, ArmorPiece boots,
                 double d_hc, double d_hl, double d_hb, double d_cl, double d_cb, double d_lb) {
            this.helmet = helmet;
            this.chestplate = chestplate;
            this.leggings = leggings;
            this.boots = boots;

            // Average of all pairs (already computed)
            this.avgDeltaE = (d_hc + d_hl + d_hb + d_cl + d_cb + d_lb) / 6.0;
            this.avgAbsoluteDistance = (
                ColorMath.calculateAbsoluteDistance(helmet.getHexcode(), chestplate.getHexcode())
                    + ColorMath.calculateAbsoluteDistance(helmet.getHexcode(), leggings.getHexcode())
                    + ColorMath.calculateAbsoluteDistance(helmet.getHexcode(), boots.getHexcode())
                    + ColorMath.calculateAbsoluteDistance(chestplate.getHexcode(), leggings.getHexcode())
                    + ColorMath.calculateAbsoluteDistance(chestplate.getHexcode(), boots.getHexcode())
                    + ColorMath.calculateAbsoluteDistance(leggings.getHexcode(), boots.getHexcode())
            ) / 6.0;

            // Calculate average delta for each piece
            double helmetAvg = (d_hc + d_hl + d_hb) / 3.0;
            double chestAvg = (d_hc + d_cl + d_cb) / 3.0;
            double legsAvg = (d_hl + d_cl + d_lb) / 3.0;
            double bootsAvg = (d_hb + d_cb + d_lb) / 3.0;

            // Find worst piece
            Map<String, Double> pieceAvgs = new HashMap<>();
            pieceAvgs.put("helmet", helmetAvg);
            pieceAvgs.put("chestplate", chestAvg);
            pieceAvgs.put("leggings", legsAvg);
            pieceAvgs.put("boots", bootsAvg);

            List<Map.Entry<String, Double>> sorted = pieceAvgs.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .toList();

            this.worstPieceType = sorted.getFirst().getKey();

            // Calculate average without worst piece (best 3 pieces)
            List<Double> best3Deltas = new ArrayList<>();
            String worst = sorted.getFirst().getKey();

            if (!worst.equals("helmet")) best3Deltas.addAll(Arrays.asList(d_hc, d_hl, d_hb));
            if (!worst.equals("chestplate")) best3Deltas.addAll(Arrays.asList(d_hc, d_cl, d_cb));
            if (!worst.equals("leggings")) best3Deltas.addAll(Arrays.asList(d_hl, d_cl, d_lb));
            if (!worst.equals("boots")) best3Deltas.addAll(Arrays.asList(d_hb, d_cb, d_lb));

            this.avgWithout1 = best3Deltas.stream().mapToDouble(Double::doubleValue).average().orElse(0);

            // Calculate average of best 2 pieces (smallest delta)
            double[] allDeltas = {d_hc, d_hl, d_hb, d_cl, d_cb, d_lb};
            Arrays.sort(allDeltas);
            this.avgWithout2 = allDeltas[0]; // Best pair

            // Compute average hex of all 4 pieces
            this.avgHex = computeAvgHex(new ArmorPiece[]{helmet, chestplate, leggings, boots});

            // Compute average hex of best 3 pieces (excluding worst)
            List<ArmorPiece> best3Pieces = new ArrayList<>(Arrays.asList(helmet, chestplate, leggings, boots));
            best3Pieces.removeIf(p -> {
                String type = PieceTypeUtil.detectPieceType(p.getPieceName());
                return worst.equals(type);
            });
            // Fallback: if nothing removed (type mismatch), use all 4
            if (best3Pieces.size() == 4) best3Pieces.remove(3);
            this.top3AvgHex = computeAvgHex(best3Pieces.toArray(new ArmorPiece[0]));
        }

        private static String computeAvgHex(ArmorPiece[] pieces) {
            int rSum = 0, gSum = 0, bSum = 0;
            int count = 0;
            for (ArmorPiece p : pieces) {
                if (p == null || p.getHexcode() == null) continue;
                ColorMath.RGB rgb = ColorMath.hexToRgb(p.getHexcode());
                rSum += rgb.r();
                gSum += rgb.g();
                bSum += rgb.b();
                count++;
            }
            if (count == 0) return "000000";
            int r = rSum / count;
            int g = gSum / count;
            int b = bSum / count;
            return String.format("%02X%02X%02X", r, g, b);
        }
    }

    private record ContextMenu(String hex, int x, int y) {
    }
}
