package schnerry.seymouranalyzer.gambling;

import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.config.ClothConfig;
import schnerry.seymouranalyzer.util.StringUtility;

import java.util.Set;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import schnerry.seymouranalyzer.util.ItemStackUtils;

public class VisitorChatListener {

    private static final VisitorRewardTracker rewards = new VisitorRewardTracker();
    private static GamblingScreen pendingScreen;
    private static LocalPlayer trackedPlayer;
    private static long pendingSince;
    private static long candidateSince;
    private static String candidateUuid;
    private static long lastTriggerMs = 0;
    private static final long COOLDOWN_MS = 15_000;
    private static final long RECENCY_WINDOW_MS = 60_000;
    private static final String SEYMOUR_COMPLETION_PHRASE = "pleasure doing business with you";

    private static final Set<Item> LEATHER_ARMOR = Set.of(
            Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE,
            Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS
    );

    public static void register() {
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            if (!ClothConfig.getInstance().isAutoRollOnVisitor()) return;

            String text = message.getString().toLowerCase();
            if (!isSeymourCompletionMessage(text)) return;

            long now = System.currentTimeMillis();
            if (now - lastTriggerMs < COOLDOWN_MS) return;
            lastTriggerMs = now;

            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null) return;
            pendingSince = now;
            candidateSince = 0;
            candidateUuid = null;
            pendingScreen = GamblingScreen.waitingForVisitor();
            mc.gui.setScreen(pendingScreen);
        });
        ClientTickEvents.END_CLIENT_TICK.register(VisitorChatListener::tick);
    }

    private static void tick(Minecraft mc) {
        if (mc.player != trackedPlayer) {
            trackedPlayer = mc.player;
            rewards.reset();
            if (pendingScreen != null) pendingScreen.failVisitorPiece();
            pendingScreen = null;
        }
        if (mc.player == null || !ClothConfig.getInstance().isAutoRollOnVisitor()) {
            if (pendingScreen != null) pendingScreen.failVisitorPiece();
            pendingScreen = null;
            rewards.reset();
            return;
        }
        long now = System.currentTimeMillis();
        Map<String, SeymourPieceResult> pieces = new HashMap<>();
        List<VisitorRewardTracker.Piece> identities = new ArrayList<>();
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            SeymourPieceResult piece = readPiece(stack);
            if (piece == null) continue;
            String uuid = ItemStackUtils.getOrCreateItemUUID(stack);
            if (uuid == null || uuid.isBlank()) continue;
            pieces.put(uuid, piece);
            identities.add(new VisitorRewardTracker.Piece(uuid, piece.timestamp));
        }
        rewards.observe(identities, now);
        if (pendingScreen == null) return;
        // The server can close the visitor menu after sending the completion message.
        if (mc.gui.screen() == null) mc.gui.setScreen(pendingScreen);
        if (mc.gui.screen() != pendingScreen) {
            pendingScreen = null;
            return;
        }
        String uuid = rewards.findReward(identities, pendingSince);
        if (uuid != null && uuid.equals(candidateUuid)) {
            if (now - candidateSince >= 200 && now - pendingSince >= 1500) {
                SeymourPieceResult piece = pieces.get(uuid);
                pendingScreen.acceptVisitorPiece(piece.rgb, piece.item);
                pendingScreen = null;
            }
        } else {
            candidateUuid = uuid;
            candidateSince = now;
        }
        if (pendingScreen != null && now - pendingSince >= 3_000) {
            pendingScreen.failVisitorPiece();
            pendingScreen = null;
            SeymourAnalyzer.LOGGER.warn("[Gambling] Could not identify a unique new visitor reward; roll cancelled");
        }
    }

    public static void triggerRollFromInventory(Minecraft mc, boolean skipRecency) {
        long searchTime = System.currentTimeMillis();
        SeymourPieceResult piece = findNewestSeymourPiece(mc, searchTime, skipRecency);

        if (piece != null) {
            SeymourAnalyzer.LOGGER.info("[Gambling] Rolling with piece: {} #{}",
                    piece.skyblockId, String.format("%06X", piece.rgb));
            mc.gui.setScreen(new GamblingScreen(piece.rgb, piece.item));
        } else {
            SeymourAnalyzer.LOGGER.info("[Gambling] No Seymour piece found, random roll");
            mc.gui.setScreen(new GamblingScreen(-1, null, RollStatsManager.Source.VISITOR));
        }
    }

    private static boolean isSeymourCompletionMessage(String rawLine) {
        String parsedMsg = StringUtility.removeFormatting(rawLine).trim().toLowerCase();

        return (parsedMsg.startsWith("offer accepted") && parsedMsg.contains("seymour"))
                || (parsedMsg.startsWith("[npc] seymour:") && parsedMsg.contains(SEYMOUR_COMPLETION_PHRASE));
    }

    private record SeymourPieceResult(int rgb, Item item, long timestamp, String skyblockId) {}

    private static SeymourPieceResult findNewestSeymourPiece(Minecraft mc, long now, boolean skipRecency) {
        LocalPlayer player = mc.player;
        if (player == null) return null;

        SeymourPieceResult best = null;

        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            SeymourPieceResult piece = readPiece(stack);
            if (piece == null) continue;
            long timestamp = piece.timestamp;

            if (!skipRecency) {
                long age = now - timestamp;
                if (age > RECENCY_WINDOW_MS || age < -5000) continue;
            }

            if (best == null || timestamp > best.timestamp) best = piece;
        }

        return best;
    }

    private static SeymourPieceResult readPiece(ItemStack stack) {
        if (stack.isEmpty() || !LEATHER_ARMOR.contains(stack.getItem())
                || !StringUtility.isSeymourArmor(stack.getHoverName().getString())) return null;
        DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
        if (dyed == null) return null;
        CompoundTag nbt = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        long timestamp = nbt.getLong("timestamp").orElse(0L);
        if (timestamp <= 0) return null;
        return new SeymourPieceResult(dyed.rgb() & 0xFFFFFF, stack.getItem(), timestamp,
                nbt.getString("id").orElse("unknown"));
    }

}
