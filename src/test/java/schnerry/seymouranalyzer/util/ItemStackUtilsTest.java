package schnerry.seymouranalyzer.util;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.DyedItemColor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemStackUtilsTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void readsBothColorSourcesAsFullHex() {
        ItemStack stack = new ItemStack(Holder.direct(Items.LEATHER_HELMET));
        stack.set(DataComponents.DYED_COLOR, new DyedItemColor(0x001111));
        assertEquals("001111", ItemStackUtils.extractHex(stack));
        CompoundTag data = new CompoundTag();
        data.putString("color", "1:2:3");
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        assertEquals("010203", ItemStackUtils.extractHex(stack));
    }

    @Test
    void ignoresMissingEmptyAndColorlessStacks() {
        assertNull(ItemStackUtils.extractHex(null));
        assertNull(ItemStackUtils.extractHex(ItemStack.EMPTY));
        assertNull(ItemStackUtils.extractHex(new ItemStack(Holder.direct(Items.STONE))));
        assertSame(ItemStack.EMPTY, ItemStackUtils.getHoveredStack(null));
    }

}
