package io.alexjoest.stackupup.mixin.early;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import io.alexjoest.stackupup.StackUpUpConfig;
import io.alexjoest.stackupup.core.InventoryStackLimitHook;
import net.minecraft.inventory.InventoryCraftResult;
import net.minecraft.inventory.InventoryCrafting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin({
    InventoryCrafting.class,
    InventoryCraftResult.class
})
abstract class VanillaCraftingInventoryLimitMixin {
    @ModifyReturnValue(
        method = VanillaInventoryTargets.METHOD_DESCRIPTOR,
        at = @At("RETURN"),
        require = 0
    )
    private int stackup$replaceCraftingLimit(int original) {
        if (!InventoryStackLimitHook.isExpansionEnabled() ||
            !InventoryStackLimitHook.isPrepared() ||
            StackLimitHooks.shouldBypassInventoryStackLimit(this)) {
            return original;
        }
        int compatibilityLimit = StackLimitHooks.getCoreInventoryStackSize(this, original);
        return Math.min(compatibilityLimit, StackUpUpConfig.compat.vanilla.craftingSlotLimit);
    }
}
