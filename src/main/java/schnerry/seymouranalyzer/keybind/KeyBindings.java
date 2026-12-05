package schnerry.seymouranalyzer.keybind;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.resources.Identifier;
import com.mojang.blaze3d.platform.InputConstants;
import schnerry.seymouranalyzer.config.ConfigScreen;
import schnerry.seymouranalyzer.debug.ItemDebugger;
import schnerry.seymouranalyzer.gui.ArmorChecklistScreen;
import schnerry.seymouranalyzer.gui.DatabaseScreen;
import schnerry.seymouranalyzer.scanner.ChestSpaceTracker;
import schnerry.seymouranalyzer.util.ItemStackUtils;

/**
 * Keybinding to open GUIs - alternative to commands
 */
public class KeyBindings {

    // Category name for key bindings
    private static final KeyMapping.Category SEYMOURANALYZER_CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("seymouranalyzer", "main"));

    private static KeyMapping openDatabaseGuiKey;
    private static KeyMapping openConfigGuiKey;
    private static KeyMapping openChecklistGuiKey;
    private static KeyMapping debugCaptureKey;
    private static KeyMapping copyPieceKey;
    private static KeyMapping openPieceInDBKey;
    private static KeyMapping highlightChestSpaceKey;

    public static void register() {
        // O for Database GUI
        openDatabaseGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.opendatabasegui",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_O,
            SEYMOURANALYZER_CATEGORY
        ));

        // I for Config GUI
        openConfigGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.openconfiggui",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_I,
            SEYMOURANALYZER_CATEGORY
        ));

        // P for Checklist GUI
        openChecklistGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.openchecklistgui",
            InputConstants.Type.KEYBOARD,
            InputConstants.KEY_P,
            SEYMOURANALYZER_CATEGORY
        ));

        // No default key for debug capture (configurable in keybind settings)
        debugCaptureKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.debugcapture",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            SEYMOURANALYZER_CATEGORY
        ));

        // No default key for copying piece hex (configurable in keybind settings)
        copyPieceKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.copypiece",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            SEYMOURANALYZER_CATEGORY
        ));

        // No default key for opening piece in database search (configurable in keybind settings)
        openPieceInDBKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.openpieceindb",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            SEYMOURANALYZER_CATEGORY
        ));

        // No default key for chest space highlight (configurable in keybind settings)
        highlightChestSpaceKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.seymouranalyzer.highlightchestspace",
            InputConstants.Type.KEYBOARD,
            InputConstants.UNKNOWN.getValue(),
            SEYMOURANALYZER_CATEGORY
        ));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (isKeyMappingBound(openDatabaseGuiKey) && openDatabaseGuiKey.consumeClick()) {
                client.gui.setScreen(new DatabaseScreen(null));
            }

            if (isKeyMappingBound(openConfigGuiKey) && openConfigGuiKey.consumeClick()) {
                client.gui.setScreen(ConfigScreen.createConfigScreen(client.gui.screen()));
            }

            if (isKeyMappingBound(openChecklistGuiKey) && openChecklistGuiKey.consumeClick()) {
                client.gui.setScreen(new ArmorChecklistScreen(null));
            }

            if (isKeyMappingBound(highlightChestSpaceKey) && highlightChestSpaceKey.consumeClick()) {
                ChestSpaceTracker.getInstance().toggleHighlight();
                if (client.player != null) {
                    client.player.sendSystemMessage(
                        net.minecraft.network.chat.Component.literal(
                            ChestSpaceTracker.getInstance().isHighlightEnabled()
                                ? "§a[Seymour] Chest Space Highlight §aON"
                                : "§c[Seymour] Chest Space Highlight §cOFF"
                        )
                    );
                }
            }
        });

        ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
            if (!(screen instanceof AbstractContainerScreen<?>)) return;
            ScreenKeyboardEvents.afterKeyPress(screen).register((Screen current, KeyEvent context) -> {
                if (isBoundKeyPress(KeyMappingHelper.getBoundKeyOf(debugCaptureKey), context)) {
                    ItemDebugger.getInstance().onCaptureKeyPressed();
                }
                if (isBoundKeyPress(KeyMappingHelper.getBoundKeyOf(copyPieceKey), context)) {
                    ItemDebugger.getInstance().copyCurrentPieceHexToClipboard();
                }
                if (isBoundKeyPress(KeyMappingHelper.getBoundKeyOf(openPieceInDBKey), context)) {
                    String hex = ItemStackUtils.extractHex(ItemStackUtils.getHoveredStack(current));
                    if (hex == null) return;
                    DatabaseScreen database = new DatabaseScreen(current);
                    database.setHexSearch(hex);
                    client.gui.setScreen(database);
                }
            });
        });
    }

    private static boolean isKeyMappingBound(KeyMapping keyMapping) {
        InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(keyMapping);
        return key != InputConstants.UNKNOWN;
    }

    private static boolean isBoundKeyPress(InputConstants.Key boundKey, KeyEvent context) {
        return boundKey != InputConstants.UNKNOWN
            && boundKey.getType() == InputConstants.Type.KEYBOARD
            && boundKey.getValue() == context.key();
    }
}
