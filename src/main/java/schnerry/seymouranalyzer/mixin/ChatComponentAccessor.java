package schnerry.seymouranalyzer.mixin;

import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import java.util.List;

@Mixin(ChatComponent.class)
public interface ChatComponentAccessor {
    @Accessor("allMessages")
    List<GuiMessage> seymour$getAllMessages();

    @Accessor("trimmedMessages")
    List<GuiMessage.Line> seymour$getTrimmedMessages();

    @Accessor("chatScrollbarPos")
    int seymour$getChatScrollbarPos();

    @Accessor("chatScrollbarPos")
    void seymour$setChatScrollbarPos(int position);

    @Invoker("getWidth")
    int seymour$getWidth();

    @Invoker("getScale")
    double seymour$getScale();
}
