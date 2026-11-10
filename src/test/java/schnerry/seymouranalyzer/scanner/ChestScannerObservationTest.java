package schnerry.seymouranalyzer.scanner;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import schnerry.seymouranalyzer.data.ArmorPiece;
import schnerry.seymouranalyzer.data.CollectionManager;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ChestScannerObservationTest {
    @TempDir
    Path directory;

    @BeforeAll
    static void initializeItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Trading with Player", "§aTrading with §b[MVP+] Player", "You          Player",
        "§aYou          §bPlayer", "  You          Player  "})
    void bothTradeFormatsUseTheSameExclusion(String title) {
        assertTrue(TradeScanner.isHypixelTradeTitle(title));
        assertTrue(ChestScanner.isExcludedContainerTitle(title));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Auctions Browser", "§aShowcase"})
    void existingMenuExclusionsRemain(String title) {
        assertTrue(ChestScanner.isExcludedContainerTitle(title));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Large Chest", "Barrel", "Ender Chest", "Your Inventory", "You"})
    void supportedNonTradeMenusRemainEligible(String title) {
        assertFalse(ChestScanner.isExcludedContainerTitle(title));
    }

    @Test
    void delayedSlotsAndProfilesAreReobservedWithoutChangingInventoryLocations() throws Exception {
        Path file = directory.resolve("collection.json");
        Files.writeString(file, """
            {"stored":{"uuid":"stored","hexcode":"001111","chestLocation":{"x":-1,"y":-1,"z":-1}},
             "inventory":{"uuid":"inventory","profileId":"original","chestLocation":{"x":3,"y":4,"z":5}}}
            """);
        CollectionManager collection = readCollection(file);
        SimpleContainer chest = new SimpleContainer(2);
        Inventory inventory = new Inventory(null, new EntityEquipment());
        inventory.setItem(0, piece("inventory"));
        List<Slot> slots = List.of(new Slot(chest, 0, 0, 0), new Slot(chest, 1, 0, 0),
            new Slot(inventory, 0, 0, 0));
        BlockPos openedChest = new BlockPos(10, 70, 20);
        ChestScanner.updateKnownPieceLocations(slots, openedChest, null, collection);
        assertEquals(-1, collection.getPiece("stored").getChestLocation().x);

        chest.setItem(0, piece("stored"));
        chest.setItem(1, piece("not-collected"));
        ChestScanner.updateKnownPieceLocations(slots, null, "new-profile", collection);
        assertEquals(-1, collection.getPiece("stored").getChestLocation().x);
        ChestScanner.updateKnownPieceLocations(slots, openedChest, null, collection);
        assertEquals(10, collection.getPiece("stored").getChestLocation().x);
        assertNull(collection.getPiece("stored").getProfileId());
        ChestScanner.updateKnownPieceLocations(slots, openedChest, "new-profile", collection);
        collection.forceSync();

        CollectionManager restored = readCollection(file);
        assertEquals(2, restored.size());
        assertEquals("new-profile", restored.getPiece("stored").getProfileId());
        assertEquals(70, restored.getPiece("stored").getChestLocation().y);
        assertEquals(20, restored.getPiece("stored").getChestLocation().z);
        assertEquals("original", restored.getPiece("inventory").getProfileId());
        assertEquals(4, restored.getPiece("inventory").getChestLocation().y);
        assertFalse(restored.hasPiece("not-collected"));
    }

    @Test
    void inventorySlotsNeverReceiveTheOpenChestCoordinate() {
        BlockPos pos = new BlockPos(10, 70, 20);
        Slot storage = new Slot(new SimpleContainer(1), 0, 0, 0);
        Slot inventory = new Slot(new Inventory(null, new EntityEquipment()), 0, 0, 0);
        assertNull(ChestScanner.getSlotLocation(inventory, pos));
        assertNull(ChestScanner.getSlotLocation(storage, null));
        ArmorPiece.ChestLocation location = ChestScanner.getSlotLocation(storage, pos);
        assertEquals(10, location.x);
        assertEquals(70, location.y);
        assertEquals(20, location.z);
    }

    @Test
    void refreshesSameScreenAndNeverSkipsARapidScreenChange() {
        ChestScanner scanner = new ChestScanner();
        assertTrue(scanner.shouldUpdateLocations(true, 1_000));
        assertFalse(scanner.shouldUpdateLocations(false, 1_249));
        assertTrue(scanner.shouldUpdateLocations(false, 1_250));
        assertTrue(scanner.shouldUpdateLocations(true, 1_251));
        assertFalse(scanner.shouldUpdateLocations(false, 1_500));
        assertTrue(scanner.shouldUpdateLocations(false, 1_501));
    }

    private static CollectionManager readCollection(Path file) throws Exception {
        var constructor = CollectionManager.class.getDeclaredConstructor(File.class);
        constructor.setAccessible(true);
        return constructor.newInstance(file.toFile());
    }

    private static ItemStack piece(String uuid) {
        ItemStack stack = new ItemStack(Holder.direct(Items.LEATHER_HELMET));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Velvet Top Hat"));
        CompoundTag data = new CompoundTag();
        data.putString("uuid", uuid);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }
}
