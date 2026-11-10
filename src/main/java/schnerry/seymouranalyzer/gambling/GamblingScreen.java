package schnerry.seymouranalyzer.gambling;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import schnerry.seymouranalyzer.gui.ModScreen;
import schnerry.seymouranalyzer.gui.RollStatsScreen;
import schnerry.seymouranalyzer.gui.ScrollbarRenderer;
import schnerry.seymouranalyzer.util.ColorMath;

import java.util.List;

/**
 * Casino-style rolling animation screen. Thanks to DotGling for the original code.
 */
public class GamblingScreen extends ModScreen {

    private static final Identifier SEYMOUR_SKIN = Identifier.fromNamespaceAndPath("seymouranalyzer", "textures/gui/seymour.png");

    private static final int    CELL_SIZE    = 56;
    private static final int    CELL_PADDING = 6;
    private static final int    CELL_STRIDE  = CELL_SIZE + CELL_PADDING;
    private static final int    TICKER_H     = CELL_SIZE + 22;
    private static final int    ROLL_DISTANCE = 68;
    private static final int    TIER_BAR_H   = 4;
    private static final int    TIER_LABEL_H = 9;
    private static final long   ROLL_MS         = 6000L;
    private static final long   INTRO_MS        = 1500L;
    private static final long   INSPECT_FADE_MS = 800L;
    private static final long   HINT_DELAY_MS   = 2500L;
    private static final double SOUND_INTERVAL_PX = CELL_STRIDE;

    private List<ItemStack> strip;
    private ItemStack winner;
    private final int winnerIndex;
    private final double initialOffset;

    private long    startMs         = -1L;
    private boolean rolling         = true;
    private long    rollingEndMs    = -1L;
    private double  scrollOffset    = 0.0;
    private double  lastSoundOffset = 0.0;
    private boolean dingPlayed      = false;
    private int inspectionScroll;
    private Button closeButton;
    private Button statsButton;
    private ItemStack hoveredPiece;
    private GamblingRoller.RollColor hoveredColor;
    private boolean visitorPending;
    private boolean visitorSimulation;
    private boolean visitorFailed;
    private int visitorRgb;
    private Item visitorItem;
    private long introStartMs = -1L;

    public static boolean isRollAnimationActive() {
        return Minecraft.getInstance().gui.screen() instanceof GamblingScreen screen && screen.rolling;
    }

    public GamblingScreen() {
        this(-1, null, RollStatsManager.Source.COMMAND);
    }

    public GamblingScreen(int winnerRgb, net.minecraft.world.item.Item winnerItem) {
        this(winnerRgb, winnerItem, RollStatsManager.Source.VISITOR);
    }

    public GamblingScreen(int winnerRgb, net.minecraft.world.item.Item winnerItem, RollStatsManager.Source source) {
        this(false);
        startRoll(winnerRgb, winnerItem, source);
    }

    public static GamblingScreen waitingForVisitor() {
        return new GamblingScreen(true);
    }

    public static GamblingScreen simulateVisitor(ItemStack heldPiece) {
        GamblingScreen screen = waitingForVisitor();
        screen.visitorSimulation = true;
        ItemStack piece = heldPiece.get(DataComponents.DYED_COLOR) != null
            ? heldPiece : GamblingRoller.randomPiece();
        screen.acceptVisitorPiece(piece.get(DataComponents.DYED_COLOR).rgb(), piece.getItem());
        return screen;
    }

    private GamblingScreen(boolean visitorPending) {
        super(Component.literal("Seymour Roll"), null);
        this.visitorPending = visitorPending;
        int sidePieces = Minecraft.getInstance().getWindow().getWidth() / (2 * CELL_STRIDE) + 2;
        winnerIndex = sidePieces + ROLL_DISTANCE;
        initialOffset = (double) sidePieces * CELL_STRIDE;
        scrollOffset = initialOffset;
        lastSoundOffset = initialOffset;
    }

    public void acceptVisitorPiece(int rgb, Item item) {
        if (!visitorPending || visitorFailed || visitorItem != null || item == null) return;
        visitorRgb = rgb;
        visitorItem = item;
    }

    public void failVisitorPiece() {
        if (!visitorPending || visitorItem != null) return;
        visitorFailed = true;
        rolling = false;
        updateButtons();
    }

    private void startRoll(int winnerRgb, Item winnerItem, RollStatsManager.Source source) {
        int sidePieces = winnerIndex - ROLL_DISTANCE;
        strip = GamblingRoller.buildRollStrip(winnerIndex + sidePieces + 1, winnerIndex, winnerRgb, winnerItem);
        winner = strip.get(winnerIndex);
        if (!visitorSimulation) RollStatsManager.getInstance().record(winner, source);
        startMs = -1L;
        visitorPending = false;
    }

    @Override
    protected void init() {
        super.init();
        this.addRenderableOnly((graphics, mouseX, mouseY, delta) ->
            graphics.fill(0, 0, this.width, this.height, visitorPending ? 0xFF080808 : 0xCC080808));
        Layout layout = layout();
        int buttonWidth = Math.max(0, Math.min(130, (layout.width() - 8) / 2));
        int center = this.width / 2;
        closeButton = Button.builder(Component.literal("Close"), button -> onClose())
            .bounds(center - buttonWidth - 4, layout.buttonsY(), buttonWidth, 20).build();
        statsButton = Button.builder(Component.literal("Roll Stats"),
                button -> this.minecraft.gui.setScreen(new RollStatsScreen(this)))
            .bounds(center + 4, layout.buttonsY(), buttonWidth, 20).build();
        this.addRenderableWidget(closeButton);
        this.addRenderableWidget(statsButton);
        updateButtons();
    }

    @Override
    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        long now = System.currentTimeMillis();
        if (visitorPending) {
            if (introStartMs < 0) introStartMs = now;
            if (!visitorFailed && visitorItem != null && now - introStartMs >= INTRO_MS) {
                startRoll(visitorRgb, visitorItem, RollStatsManager.Source.VISITOR);
            } else {
                renderVisitorIntro(g, now);
                return;
            }
        }
        if (startMs < 0) startMs = now;
        long elapsed = now - startMs;

        if (rolling) {
            double t  = Math.min(1.0, elapsed / (double) ROLL_MS);
            double tE = 1.0 - Math.pow(1.0 - t, 3);
            double newOffset = initialOffset + tE * ROLL_DISTANCE * CELL_STRIDE;

            double speed = newOffset - scrollOffset;
            if (newOffset - lastSoundOffset >= SOUND_INTERVAL_PX) {
                lastSoundOffset += SOUND_INTERVAL_PX;
                float speedFraction = (float)(speed / (CELL_STRIDE * 0.5));
                float pitch = 0.6f + Math.min(0.9f, speedFraction * 1.5f);
                playTick(pitch);
            }

            scrollOffset = newOffset;

            if (elapsed >= ROLL_MS) {
                rolling      = false;
                rollingEndMs = now;
                scrollOffset = (double) winnerIndex * CELL_STRIDE;
            }
        } else if (!dingPlayed) {
            dingPlayed = true;
            playDing();
        }

        Layout layout = layout();
        inspectionScroll = layout.clampScroll(inspectionScroll);
        renderHeader(g, layout, now);
        renderTicker(g, now, layout, mouseX, mouseY);
        int progressY = layout.tickerTop() + layout.tickerHeight() + 4;
        g.fill(0, progressY, this.width, progressY + 3, 0xFF303030);
        g.fill(0, progressY, (int)(this.width * Math.min(1.0, elapsed / (double)ROLL_MS)),
            progressY + 3, 0xFFFFCC00);
        if (!rolling) renderInspectionPanel(g, now, layout);
        updateButtons();
    }

    private Layout layout() {
        GamblingRoller.RollColor color = winner == null ? null : GamblingRoller.getRollColor(winner);
        return Layout.of(this.width, this.height, TICKER_H,
            color == null ? 0 : color.topMatches().size());
    }

    private void updateButtons() {
        if (closeButton != null) closeButton.visible = closeButton.active = !rolling;
        if (statsButton != null) statsButton.visible = statsButton.active = !rolling && !visitorPending;
    }

    private void renderVisitorIntro(GuiGraphicsExtractor g, long now) {
        int cx = width / 2;
        int bottom = Math.max(0, Math.min(height - 4, layout().buttonsY() - 5));
        int panelHeight = Math.min(130, bottom);
        int top = Math.max(0, (bottom - panelHeight) / 2);
        int left = Math.max(4, cx - 120);
        int right = Math.min(width - 4, cx + 120);
        if (right <= left || panelHeight < 30) return;
        long elapsed = Math.max(0, now - introStartMs);
        double seconds = elapsed / 1000.0;
        g.enableScissor(left, top, right, top + panelHeight);
        g.fill(left, top, right, top + panelHeight, 0xFF1B1027);
        g.fill(left + 2, top + 2, right - 2, top + panelHeight - 2, 0xFF26132D);
        g.fill(left, top, right, top + 2, 0xFFD4A14A);
        g.fill(left, top + panelHeight - 2, right, top + panelHeight, 0xFFD4A14A);
        int sweep = left + (int) ((elapsed % 2200L) * (right - left + 30L) / 2200L) - 30;
        g.fill(sweep, top + 2, sweep + 18, top + 3, 0xFFFFE5A0);
        g.centeredText(font, fitText(visitorSimulation ? "SEYMOUR TEST ROLL" : "SEYMOUR'S ROLL",
            right - left - 12), cx, top + 10, 0xFFFFD786);

        int portraitSize = Math.min(54, Math.max(18, panelHeight - 64));
        int portraitX = cx - portraitSize - 12;
        int portraitY = top + 33 + (int) (Math.sin(seconds * 4) * 2);
        for (int i = 0; i < 6; i++) {
            double angle = seconds * 1.7 + i * Math.PI / 3;
            int sx = portraitX + portraitSize / 2 + (int) (Math.cos(angle) * (portraitSize / 2 + 8));
            int sy = portraitY + portraitSize / 2 + (int) (Math.sin(angle) * (portraitSize / 2 + 5));
            int sparkle = i % 2 == 0 ? 2 : 1;
            g.fill(sx - sparkle, sy, sx + sparkle + 1, sy + 1, 0xFFFFD777);
            g.fill(sx, sy - sparkle, sx + 1, sy + sparkle + 1, 0xFFFFD777);
        }
        float pop = (float) Math.min(1.0, 0.7 + elapsed / 500.0);
        g.pose().pushMatrix();
        g.pose().translate(portraitX + portraitSize / 2f, portraitY + portraitSize / 2f);
        g.pose().rotate((float) (Math.sin(seconds * 3) * 0.06));
        g.pose().scale(pop, pop);
        renderSeymourPortrait(g, -portraitSize / 2, -portraitSize / 2, portraitSize);
        g.pose().popMatrix();

        if (!visitorFailed && elapsed < INTRO_MS) {
            String countdown = Integer.toString(visitorCountdown(elapsed));
            float pulse = (float) (2.5 + 0.35 * (1 - (elapsed % 750) / 750.0));
            g.pose().pushMatrix();
            g.pose().translate(cx + 28, top + 48);
            g.pose().scale(pulse, pulse);
            g.centeredText(font, countdown, 0, 0, 0xFFFFD777);
            g.pose().popMatrix();
        }
        String status;
        if (visitorFailed) status = "Reward could not be detected";
        else if (elapsed < INTRO_MS) status = "Get ready...";
        else status = "Awaiting reward" + ".".repeat((int) ((now / 400) % 4));
        g.centeredText(font, fitText(status, Math.max(0, right - left - 8)), cx, top + panelHeight - 23,
            visitorFailed ? 0xFFFF7777 : 0xFFDDC49A);
        int progressWidth = Math.max(0, right - left - 20);
        g.fill(left + 10, top + panelHeight - 8, left + 10 + progressWidth, top + panelHeight - 6, 0xFF56324C);
        g.fill(left + 10, top + panelHeight - 8,
            left + 10 + (int) (progressWidth * Math.min(1.0, elapsed / (double) INTRO_MS)),
            top + panelHeight - 6, 0xFFFFC65C);
        g.disableScissor();
    }

    static int visitorCountdown(long elapsed) {
        return (int) Math.max(0, 2 - Math.max(0, elapsed) / 750);
    }

    private void renderSeymourPortrait(GuiGraphicsExtractor g, int x, int y, int size) {
        g.blit(RenderPipelines.GUI_TEXTURED, SEYMOUR_SKIN, x, y, 8, 8, size, size, 8, 8, 64, 32);
        g.blit(RenderPipelines.GUI_TEXTURED, SEYMOUR_SKIN, x, y, 40, 8, size, size, 8, 8, 64, 32);
    }

    private void renderHeader(GuiGraphicsExtractor g, Layout layout, long now) {
        int center = this.width / 2;
        g.centeredText(this.font, visitorSimulation ? "SEYMOUR TEST ROLL" : "SEYMOUR ROLL", center, layout.headerY() + 2, 0xFFFFCC00);
        String status;
        if (rolling) status = "Rolling...";
        else if (layout.maxScroll() > 0) status = "Result revealed · Scroll to inspect details";
        else status = "Result revealed · Selected match follows your priorities";
        if (!rolling && now - rollingEndMs > HINT_DELAY_MS) status += " · ESC to close";
        g.centeredText(this.font, fitText(status, Math.max(0, layout.width() - 8)), center,
            layout.headerY() + 17, 0xFFAAAAAA);
    }

    private void playTick(float pitch) {
        if (this.minecraft == null) return;
        this.minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch)
        );
    }

    private void playDing() {
        if (this.minecraft == null) return;
        this.minecraft.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.2f)
        );
    }

    private void renderTicker(GuiGraphicsExtractor g, long now, Layout layout, int mouseX, int mouseY) {
        int cx = this.width  / 2;
        int stripTop = layout.tickerTop();
        int stripBottom = stripTop + layout.tickerHeight();
        if (layout.tickerHeight() <= 0) return;

        g.enableScissor(0, stripTop, this.width, stripBottom);
        g.fill(0, stripTop, this.width, stripBottom, 0xFF111111);
        g.fill(0, stripTop, this.width, stripTop + 2, 0xFFAA8833);
        g.fill(0, stripBottom - 2, this.width, stripBottom, 0xFFAA8833);

        g.fill(cx - CELL_SIZE / 2 - 4, stripTop,
                cx + CELL_SIZE / 2 + 4, stripBottom, 0x33FFDD55);

        int itemAreaTop    = stripTop + 4;
        int itemAreaBottom = stripBottom - TIER_BAR_H - TIER_LABEL_H - 3;

        for (int i = 0; i < strip.size(); i++) {
            int cellLeft = (int)(cx - scrollOffset + (long) i * CELL_STRIDE - (double) CELL_SIZE / 2);
            if (cellLeft >= this.width) break;
            if (cellLeft + CELL_SIZE <= 0) continue;

            ItemStack stack    = strip.get(i);
            boolean   isWinner = (i == winnerIndex && !rolling);
            if ((!rolling || i != winnerIndex) && mouseX >= Math.max(0, cellLeft)
                    && mouseX < Math.min(this.width, cellLeft + CELL_SIZE)
                    && mouseY >= itemAreaTop && mouseY < stripBottom - 2) {
                renderPieceTooltip(g, stack, mouseX, mouseY);
            }

            GamblingRoller.RollColor rc  = GamblingRoller.getRollColor(stack);
            GamblingRoller.Tier      tier = (rc != null) ? rc.tier() : GamblingRoller.Tier.UNKNOWN;
            int tierRgb = (rc != null) ? rc.resolveTierColor(now) : tier.resolveColor(now);

            boolean isOneOfOne = (tier == GamblingRoller.Tier.ONE_OF_ONE);
            int cellBg = isWinner ? 0xFF1E1A00
                       : isOneOfOne ? (0xFF000000 | (~tierRgb & 0xFFFFFF))
                       : 0xFF1C1C1C;

            g.fill(cellLeft, itemAreaTop,
                    cellLeft + CELL_SIZE, stripBottom - 2,
                    cellBg);

            int itemCy = (itemAreaTop + itemAreaBottom) / 2;
            renderItemScaled2x(g, stack, cellLeft + CELL_SIZE / 2 - 8, itemCy - 8);

            String label  = tier.label;
            int    labelX = cellLeft + (CELL_SIZE - this.font.width(label)) / 2;
            int    labelY = itemAreaBottom + 1;
            g.text(this.font, label, labelX, labelY, 0xFF000000 | tierRgb);

            int barTop = stripBottom - TIER_BAR_H - 2;
            g.fill(cellLeft, barTop, cellLeft + CELL_SIZE, barTop + TIER_BAR_H,
                    0xFF000000 | tierRgb);
        }

        g.disableScissor();
        drawDownArrow(g, cx, stripTop - 2);
    }

    private void renderPieceTooltip(GuiGraphicsExtractor g, ItemStack stack, int mouseX, int mouseY) {
        if (hoveredPiece != stack) {
            hoveredPiece = stack;
            hoveredColor = GamblingRoller.getRollColor(stack);
            if (hoveredColor != null && hoveredColor.selectedMatch() != null
                    && hoveredColor.selectedMatch().matchHex().isEmpty()) {
                hoveredColor = GamblingRoller.classifyColor(hoveredColor.rgb(), false);
            }
        }
        GamblingRoller.GamblingMatch match = hoveredColor == null ? null : hoveredColor.selectedMatch();
        List<Component> lines = List.of(
            Component.literal(GamblingRoller.getPieceTypeName(stack)),
            Component.literal("§e" + GamblingRoller.getHexString(stack)),
            Component.literal("§7Selected match (your priorities):"),
            Component.literal(match == null ? "Unknown" : match.name() + " · #" + match.matchHex()),
            Component.literal(match == null ? "" : match.tier().label + " · ΔE " + String.format("%.2f", match.deltaE()))
        );
        g.setComponentTooltipForNextFrame(this.font, lines, mouseX, mouseY);
    }

    private void renderItemScaled2x(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
        g.pose().pushMatrix();
        g.pose().translate(x + 8f, y + 8f);
        g.pose().scale(2.0f, 2.0f);
        g.item(stack, -8, -8);
        g.pose().popMatrix();
    }

    private void drawDownArrow(GuiGraphicsExtractor g, int cx, int tipY) {
        for (int i = 0; i < 8; i++) {
            int half = 7 - i;
            g.fill(cx - half, tipY - 8 + i, cx + half + 1, tipY - 7 + i, 0xFFFFCC00);
        }
    }

    private void renderInspectionPanel(GuiGraphicsExtractor g, long now, Layout layout) {
        if (layout.inspectionHeight() <= 4 || layout.width() <= 4) return;
        int alpha = (int)(Math.min(1.0, (now - rollingEndMs) / (double)INSPECT_FADE_MS) * 255) & 0xFF;
        int px = layout.x();
        int py = layout.inspectionTop();
        int panelBottom = py + layout.inspectionHeight();
        GamblingRoller.RollColor color = GamblingRoller.getRollColor(winner);
        GamblingRoller.GamblingMatch selected = color == null ? null : color.selectedMatch();
        int tierRgb = color == null ? GamblingRoller.Tier.UNKNOWN.displayColor : color.resolveTierColor(now);
        int border = (alpha << 24) | tierRgb;
        g.fill(px, py, px + layout.width(), panelBottom, (alpha << 24) | 0x0D0D0D);
        g.fill(px, py, px + layout.width(), py + 2, border);
        g.fill(px, panelBottom - 2, px + layout.width(), panelBottom, border);
        g.fill(px, py, px + 2, panelBottom, border);
        g.fill(px + layout.width() - 2, py, px + layout.width(), panelBottom, border);

        g.enableScissor(px + 2, py + 2, px + layout.width() - 2, panelBottom - 2);
        int contentY = py - inspectionScroll;
        int itemSide = layout.compact() ? 48 : 80;
        int itemX = px + (layout.compact() ? 12 : 14);
        int itemY = contentY + (layout.compact() ? 12 : 30);
        g.pose().pushMatrix();
        g.pose().translate(itemX + itemSide / 2f, itemY + itemSide / 2f);
        g.pose().scale(itemSide / 16f, itemSide / 16f);
        g.item(winner, -8, -8);
        g.pose().popMatrix();

        int headerX = px + (layout.compact() ? 76 : 108);
        int headerWidth = Math.max(0, px + layout.width() - 12 - headerX);
        g.text(this.font, fitText(GamblingRoller.getPieceTypeName(winner), headerWidth),
            headerX, contentY + 12, (alpha << 24) | 0xFFFFFF);
        String hex = GamblingRoller.getHexString(winner);
        g.text(this.font, fitText(hex, headerWidth), headerX, contentY + 27, (alpha << 24) | 0xFFCC00);
        int swatchX = headerX + this.font.width(hex) + 8;
        if (swatchX + 11 < px + layout.width() - 12) drawSwatch(g, winner, swatchX, contentY + 26, 11, 11, alpha);

        int textX = layout.compact() ? px + 12 : headerX;
        int textWidth = Math.max(0, px + layout.width() - 14 - textX);
        int selectedY = contentY + (layout.compact() ? 70 : 48);
        g.text(this.font, fitText("SELECTED MATCH (PRIORITY)", textWidth), textX, selectedY, (alpha << 24) | 0x888888);
        g.text(this.font, fitText(selected == null ? "Unknown" : selected.name(), textWidth),
            textX, selectedY + 14, (alpha << 24) | 0xFFFFFF);
        String selectedScore = selected == null ? "No match available"
            : selected.tier().label + " · ΔE " + String.format("%.2f", selected.deltaE())
                + " · Abs " + ColorMath.calculateAbsoluteDistance(hex.replace("#", ""), selected.matchHex());
        g.text(this.font, fitText(selectedScore, textWidth), textX, selectedY + 28, (alpha << 24) | tierRgb);

        List<GamblingRoller.GamblingMatch> matches = color == null ? List.of() : color.topMatches();
        if (!matches.isEmpty()) {
            int matchY = selectedY + 50;
            g.text(this.font, fitText("CLOSEST BY DELTA E", textWidth), textX, matchY, (alpha << 24) | 0x888888);
            matchY += 14;
            for (int index = 0; index < Math.min(3, matches.size()); index++) {
                GamblingRoller.GamblingMatch match = matches.get(index);
                String score = String.format("ΔE %.2f  Abs %d", match.deltaE(),
                    ColorMath.calculateAbsoluteDistance(hex.replace("#", ""), match.matchHex()));
                int scoreWidth = this.font.width(score);
                String name = fitText((index + 1) + ". " + match.name(), Math.max(0, textWidth - scoreWidth - 10));
                g.text(this.font, name, textX, matchY, (alpha << 24) | 0xFFFFFF);
                g.text(this.font, score, textX + textWidth - scoreWidth, matchY,
                    (alpha << 24) | match.tier().resolveColor(now));
                matchY += 14;
            }
        }
        g.disableScissor();
        if (layout.maxScroll() > 0 && layout.inspectionHeight() > 24) {
            ScrollbarRenderer.renderVerticalScrollbar(g, px + layout.width() - 8, py + 2,
                layout.inspectionHeight() - 4, inspectionScroll, layout.contentHeight(), layout.inspectionHeight());
        }
    }

    private String fitText(String text, int maxWidth) {
        if (this.font.width(text) <= maxWidth) return text;
        if (maxWidth < this.font.width("…")) return "";
        int end = text.length();
        while (end > 0 && this.font.width(text.substring(0, end) + "…") > maxWidth) end--;
        return text.substring(0, end) + "…";
    }

    private void drawSwatch(GuiGraphicsExtractor g, ItemStack stack,
                            int x, int y, int w, int h, int a) {
        DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
        if (dyed == null) return;
        int rgb    = dyed.rgb() & 0xFFFFFF;
        int border = (a << 24);
        g.fill(x, y, x + w, y + h, (a << 24) | rgb);
        g.fill(x,         y,         x + w, y + 1,     border);
        g.fill(x,         y + h - 1, x + w, y + h,     border);
        g.fill(x,         y,         x + 1, y + h,     border);
        g.fill(x + w - 1, y,         x + w, y + h,     border);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent keyEvent) {
        return !rolling && super.keyPressed(keyEvent);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        Layout layout = layout();
        if (!rolling && layout.maxScroll() > 0 && mouseX >= layout.x() && mouseX < layout.x() + layout.width()
                && mouseY >= layout.inspectionTop() && mouseY < layout.inspectionTop() + layout.inspectionHeight()) {
            inspectionScroll = layout.clampScroll(inspectionScroll + (verticalAmount < 0 ? 14 : verticalAmount > 0 ? -14 : 0));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    record Layout(int x, int width, int headerY, int tickerTop, int tickerHeight,
                                int inspectionTop, int inspectionHeight, int contentHeight, int buttonsY,
                                boolean compact) {
        static Layout of(int screenWidth, int screenHeight, int requestedTickerHeight, int matchCount) {
            int margin = Math.min(12, Math.max(0, Math.min(screenWidth, screenHeight) / 2));
            int width = Math.min(560, Math.max(0, screenWidth - margin * 2));
            int headerHeight = Math.min(44, Math.max(0, screenHeight - margin * 2 - 44));
            int tickerHeight = Math.min(requestedTickerHeight,
                Math.max(0, screenHeight - margin * 2 - headerHeight - 44));
            boolean compact = width < 420;
            int rows = Math.clamp(matchCount, 0, 3);
            int contentHeight = rows == 0 ? (compact ? 126 : 100) : (compact ? 154 : 126) + rows * 14;
            int inspectionHeight = Math.min(contentHeight,
                Math.max(0, screenHeight - margin * 2 - headerHeight - tickerHeight - 44));
            int totalHeight = headerHeight + tickerHeight + 14 + inspectionHeight + 10 + 20;
            int headerY = Math.max(0, (screenHeight - totalHeight) / 2);
            int tickerTop = headerY + headerHeight;
            int inspectionTop = tickerTop + tickerHeight + 14;
            return new Layout(Math.max(0, (screenWidth - width) / 2), width, headerY,
                tickerTop, tickerHeight, inspectionTop, inspectionHeight, contentHeight,
                inspectionTop + inspectionHeight + 10, compact);
        }

        int maxScroll() { return Math.max(0, contentHeight - inspectionHeight); }

        int clampScroll(int scroll) { return Math.clamp(scroll, 0, maxScroll()); }
    }
}
