package schnerry.seymouranalyzer.scanner;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.data.ArmorPiece;
import schnerry.seymouranalyzer.data.CollectionManager;
import schnerry.seymouranalyzer.util.SkyBlockProfileTracker;

import java.io.File;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import static org.junit.jupiter.api.Assertions.*;

class TradeProfilePersistenceTest {
    private static final String PROFILE_A = "11111111-1111-1111-1111-111111111111";
    private static final String PROFILE_B = "22222222-2222-2222-2222-222222222222";

    @TempDir
    Path directory;

    @AfterEach
    void resetTracker() {
        SkyBlockProfileTracker.reset();
    }

    @Test
    void delayedBadgeKeepsObservedProfileAndCannotOverwriteExistingUuidsOrReplay() throws Exception {
        CollectionManager collection = readCollection();
        ArmorPiece existing = piece("existing");
        existing.setProfileId(PROFILE_B);
        existing.setChestLocation(new ArmorPiece.ChestLocation(1, 2, 3));
        collection.addPiece(existing, PROFILE_B);

        confirmProfile("Apple", PROFILE_A);
        TradeScanner scanner = new TradeScanner();
        scanner.beginTrade("Partner", SkyBlockProfileTracker.getActiveProfileId().orElseThrow());
        incoming(scanner).put("received", piece("received"));
        incoming(scanner).put("existing", piece("existing"));
        incoming(scanner).put("duplicate", piece("received"));
        confirmProfile("Banana", PROFILE_B);
        TradeScanner.TradeBadge badge = scanner.createAddBadge("badge-a");
        scanner.storeAddBadge(badge);
        scanner.resetTrade();

        assertEquals(PROFILE_A, badge.getProfileId());
        assertEquals(3, badge.size());
        assertEquals(1, scanner.addReceivedPieces("badge-a", collection));
        assertEquals(-1, scanner.addReceivedPieces("badge-a", collection));
        assertNull(scanner.getAddBadge("badge-a"));
        CollectionManager restored = readCollection();
        assertEquals(2, restored.size());
        assertEquals(PROFILE_A, restored.getPiece("received").getProfileId());
        assertEquals(PROFILE_B, restored.getPiece("existing").getProfileId());
        assertEquals(2, restored.getPiece("existing").getChestLocation().y);
        assertEquals(123L, restored.getPiece("received").getTimestamp());
        assertEquals("001111", restored.getPiece("received").getHexcode());
    }

    @Test
    void unknownTradeContextStaysUnassignedWhileFreshObservationsUseCurrentProfile() throws Exception {
        SkyBlockProfileTracker.reset();
        TradeScanner scanner = new TradeScanner();
        scanner.beginTrade("Partner", SkyBlockProfileTracker.getActiveProfileId().orElse(null));
        incoming(scanner).put("unknown", piece("unknown"));
        confirmProfile("Banana", PROFILE_B);
        TradeScanner.TradeBadge badge = scanner.createAddBadge("unknown-badge");
        scanner.storeAddBadge(badge);
        assertNull(badge.getProfileId());

        CollectionManager collection = readCollection();
        assertEquals(1, scanner.addReceivedPieces("unknown-badge", collection));
        collection.addPiece(piece("fresh"));
        ArmorPiece assigned = piece("already-assigned");
        assigned.setProfileId(PROFILE_A);
        collection.addPiece(assigned, PROFILE_B);
        collection.forceSync();

        CollectionManager restored = readCollection();
        assertNull(restored.getPiece("unknown").getProfileId());
        assertEquals(PROFILE_B, restored.getPiece("fresh").getProfileId());
        assertEquals(PROFILE_A, restored.getPiece("already-assigned").getProfileId());
        assertTrue(collection.updatePieceLocation("unknown", new ArmorPiece.ChestLocation(4, 5, 6), PROFILE_B));
        collection.forceSync();
        assertEquals(PROFILE_B, readCollection().getPiece("unknown").getProfileId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void connectionResetDropsIncompleteTradeButPreservesCompletedBadges() throws Exception {
        TradeScanner.register();
        TradeScanner scanner = TradeScanner.getInstance();
        scanner.beginTrade("Partner A", PROFILE_A);
        incoming(scanner).put("received", piece("received"));
        scanner.storeAddBadge(scanner.createAddBadge("completed"));
        ((Set<String>) state(scanner, "outgoingUuids")).add("outgoing");
        ((Set<String>) state(scanner, "playerInventorySnapshot")).add("owned");
        var completion = TradeScanner.class.getDeclaredField("completionPending");
        completion.setAccessible(true);
        completion.setBoolean(scanner, true);
        var closedAt = TradeScanner.class.getDeclaredField("lastTradeClosedMs");
        closedAt.setAccessible(true);
        closedAt.setLong(scanner, 123L);
        ClientPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(null, null);

        assertEquals(false, state(scanner, "tradeActive"));
        assertEquals(false, state(scanner, "completionPending"));
        assertEquals(0L, state(scanner, "lastTradeClosedMs"));
        assertTrue(incoming(scanner).isEmpty());
        assertTrue(((Set<?>) state(scanner, "outgoingUuids")).isEmpty());
        assertTrue(((Set<?>) state(scanner, "playerInventorySnapshot")).isEmpty());
        assertNotNull(scanner.getAddBadge("completed"));
        scanner.beginTrade("Partner B", null);
        TradeScanner.TradeBadge next = scanner.createAddBadge("next");
        assertNull(next.getProfileId());
        assertEquals(0, next.size());
        assertEquals("Partner B", next.getTradePartner());
        ClientPlayConnectionEvents.JOIN.invoker().onPlayReady(null, null, null);
        assertEquals(false, state(scanner, "tradeActive"));
    }

    private CollectionManager readCollection() throws Exception {
        var constructor = CollectionManager.class.getDeclaredConstructor(File.class);
        constructor.setAccessible(true);
        return constructor.newInstance(directory.resolve("collection.json").toFile());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, ArmorPiece> incoming(TradeScanner scanner) throws Exception {
        return (Map<String, ArmorPiece>) state(scanner, "incomingPieces");
    }

    private static Object state(TradeScanner scanner, String name) throws Exception {
        var field = TradeScanner.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(scanner);
    }

    private static void confirmProfile(String name, String profileId) throws Exception {
        var handler = SkyBlockProfileTracker.class.getDeclaredMethod("handleMessage", String.class,
            boolean.class, Instant.class, BiConsumer.class);
        handler.setAccessible(true);
        BiConsumer<String, String> discard = (id, label) -> {};
        handler.invoke(null, "You are playing on profile: " + name, false, Instant.EPOCH, discard);
        handler.invoke(null, "Profile ID: " + profileId, false, Instant.EPOCH, discard);
    }

    private static ArmorPiece piece(String uuid) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setPieceName("Velvet Top Hat");
        piece.setHexcode("001111");
        piece.setTimestamp(123L);
        return piece;
    }
}
