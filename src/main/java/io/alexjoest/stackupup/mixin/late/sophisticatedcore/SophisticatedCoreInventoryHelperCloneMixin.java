package io.alexjoest.stackupup.mixin.late.sophisticatedcore;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.compat.sophisticatedcore.SophisticatedCoreCapacity;
import io.alexjoest.stackupup.compat.sophisticatedcore.SophisticatedCoreStackLimitProvider;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.exiledradio.scorelegacy.util.InventoryHelper$1", remap = false)
abstract class SophisticatedCoreInventoryHelperCloneMixin {
    @Shadow
    @Final
    private IItemHandler val$inventory;

    @ModifyReturnValue(
        method = "getStackLimit(ILnet/minecraft/item/ItemStack;)I",
        at = @At("RETURN"),
        require = 0
    )
    private int stackupup$useInventoryItemLimit(int original, int slot, ItemStack stack) {
        boolean coreInventory = val$inventory instanceof SophisticatedCoreStackLimitProvider;
        int coreStackLimit = coreInventory
            ? ((SophisticatedCoreStackLimitProvider) val$inventory).stackupup$getMaxStackSizeFor(slot, stack)
            : original;
        return SophisticatedCoreCapacity.resolveCloneStackLimit(coreInventory, original, coreStackLimit);
    }
}
