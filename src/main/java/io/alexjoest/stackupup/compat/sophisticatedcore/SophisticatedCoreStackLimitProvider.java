package io.alexjoest.stackupup.compat.sophisticatedcore;

import net.minecraft.item.ItemStack;

public interface SophisticatedCoreStackLimitProvider {
    int stackupup$getMaxStackSizeFor(int slot, ItemStack stack);
}
