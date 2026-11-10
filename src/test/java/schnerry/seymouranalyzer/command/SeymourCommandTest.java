package schnerry.seymouranalyzer.command;

import com.mojang.brigadier.CommandDispatcher;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SeymourCommandTest {
    @Test
    void visitorPreviewIsRegisteredWithoutReplacingExistingCommands() {
        var dispatcher = new CommandDispatcher<FabricClientCommandSource>();
        SeymourCommand.register(dispatcher);
        var root = dispatcher.getRoot().getChild("seymour");
        var debug = root.getChild("debug");
        assertNotNull(debug.getChild("visitorroll").getCommand());
        assertNotNull(debug.getChild("profile").getCommand());
        assertNotNull(debug.getChild("item").getCommand());
        assertNotNull(root.getChild("roll").getCommand());
    }
}
