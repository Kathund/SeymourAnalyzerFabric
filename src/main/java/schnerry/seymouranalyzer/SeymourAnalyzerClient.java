package schnerry.seymouranalyzer;

import lombok.Getter;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import schnerry.seymouranalyzer.command.SeymourCommand;
import schnerry.seymouranalyzer.data.ChecklistCacheGenerator;
import schnerry.seymouranalyzer.data.CollectionManager;
import schnerry.seymouranalyzer.data.ColorDataRebuildManager;
import schnerry.seymouranalyzer.debug.ItemDebugger;
import schnerry.seymouranalyzer.gambling.VisitorChatListener;
import schnerry.seymouranalyzer.gambling.RollStatsManager;
import schnerry.seymouranalyzer.gui.GuiScaleManager;
import schnerry.seymouranalyzer.keybind.KeyBindings;
import schnerry.seymouranalyzer.render.BlockHighlighter;
import schnerry.seymouranalyzer.render.ChestSpaceHighlighter;
import schnerry.seymouranalyzer.render.HexTooltipRenderer;
import schnerry.seymouranalyzer.render.InfoBoxRenderer;
import schnerry.seymouranalyzer.render.ItemSlotHighlighter;
import schnerry.seymouranalyzer.scanner.ChestScanner;
import schnerry.seymouranalyzer.scanner.ChestSpaceTracker;
import schnerry.seymouranalyzer.scanner.TradeScanner;
import schnerry.seymouranalyzer.util.SkyBlockProfileTracker;

/**
 * Client-side initialization
 */
public class SeymourAnalyzerClient implements ClientModInitializer {
    @Getter
    private static ChestScanner chestScanner;

    @Override
    public void onInitializeClient() {
        SeymourAnalyzer.LOGGER.info("Initializing Seymour Analyzer client...");

        // Initialize scanner
        chestScanner = new ChestScanner();
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> chestScanner.resetContainerTracking());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> chestScanner.resetContainerTracking());

        // Initialize BlockHighlighter; actual world rendering now happens via DebugRendererMixin gizmos
        BlockHighlighter.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized BlockHighlighter");

        // Initialize ChestSpaceHighlighter (tracks and renders chests with free space)
        ChestSpaceHighlighter.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized ChestSpaceHighlighter");

        // Initialize ItemSlotHighlighter (registers screen render events)
        ItemSlotHighlighter.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized ItemSlotHighlighter");

        // Initialize InfoBoxRenderer (registers screen render events)
        InfoBoxRenderer.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized InfoBoxRenderer");

        // Initialize ItemDebugger (for /seymour debug item).
        ItemDebugger.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized ItemDebugger");

        // Initialize HexTooltipRenderer (shows hex on item tooltips like F3+H)
        HexTooltipRenderer.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized HexTooltipRenderer");

        // Initialize GuiScaleManager (handles automatic GUI scale forcing)
        GuiScaleManager.getInstance();
        SeymourAnalyzer.LOGGER.info("Initialized GuiScaleManager");

        // Register Seymour visitor chat listener (for auto-roll gambling)
        VisitorChatListener.register();

        // Register TradeScanner chat listener (for trade-completion detection)
        TradeScanner.register();

        // Track the active Hypixel SkyBlock profile and profile ID.
        SkyBlockProfileTracker.register();

        ChecklistCacheGenerator.requestGeneration();

        // Register keybindings (Press O to open GUI)
        KeyBindings.register();
        SeymourAnalyzer.LOGGER.info("Registered keybindings");

        // Register commands (MUST be in client initializer for client commands)
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            SeymourCommand.register(dispatcher);
            SeymourAnalyzer.LOGGER.info("Registered /seymour commands");
        });

        // Register client tick for scanner
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ColorDataRebuildManager.tick(client);
            if (client.player != null && client.level != null) {
                chestScanner.tick(client);
                TradeScanner.getInstance().tick(client);
                // Tick collection manager for auto-save
                CollectionManager.getInstance().tick();
                
                // Update chest space highlights and tick tracker for auto-save
                ChestSpaceHighlighter.getInstance().updateFromCache();
                ChestSpaceTracker.getInstance().tick();
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (!RollStatsManager.flushIfInitialized()) SeymourAnalyzer.LOGGER.error("Roll history still has unsaved data at shutdown");
        });

        // Register shutdown hook to save collection on exit
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            SeymourAnalyzer.LOGGER.info("Saving collection on shutdown...");
            CollectionManager.getInstance().forceSync();
            RollStatsManager.flushIfInitialized();
        }, "CollectionShutdownSaver"));

        SeymourAnalyzer.LOGGER.info("Seymour Analyzer client initialized!");
    }

    public static ChestScanner getScanner() {
        return chestScanner;
    }
}
