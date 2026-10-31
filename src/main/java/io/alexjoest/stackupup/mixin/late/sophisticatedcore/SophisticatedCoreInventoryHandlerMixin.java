package io.alexjoest.stackupup.mixin.late.sophisticatedcore;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import io.alexjoest.stackupup.compat.sophisticatedcore.SophisticatedCoreCapacity;
import io.alexjoest.stackupup.compat.sophisticatedcore.SophisticatedCoreStackLimitProvider;
import net.minecraft.item.ItemStack;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.gen.Invoker;

@Pseudo
@Mixin(targets = "com.exiledradio.scorelegacy.inventory.InventoryHandler", remap = false)
abstract class SophisticatedCoreInventoryHandlerMixin implements SophisticatedCoreStackLimitProvider {
    @ModifyReturnValue(
        method = "getBaseStackLimit(Lnet/minecraft/item/ItemStack;)I",
        at = @At("RETURN"),
        require = 0
    )
    private int stackupup$expandBaseStackLimit(int original, ItemStack stack) {
        int itemLimit = stack.getMaxStackSize();
        int nativeSlotLimit = stackupup$getBaseSlotLimit();
        if (itemLimit <= 64 || nativeSlotLimit < 64 || !stackupup$canStackBeyondNormal(stack)) {
            return original;
        }

        int compatibilityLimit = StackLimitHooks.getInventoryCompatibilityStackSize(this, 64);
        return SophisticatedCoreCapacity.resolveBaseStackLimit(
            original,
            itemLimit,
            nativeSlotLimit,
            stackupup$getStackSizeMultiplier(),
            compatibilityLimit,
            true
        );
    }

    @ModifyExpressionValue(
        method = "getSlotLimit(I)I",
        at = @At(
            value = "FIELD",
            target = "Lcom/exiledradio/scorelegacy/inventory/InventoryHandler;slotLimit:I",
            opcode = Opcodes.GETFIELD
        ),
        require = 0
    )
    private int stackupup$expandOrdinarySlotLimit(int original) {
        int compatibilityLimit = StackLimitHooks.getInventoryCompatibilityStackSize(this, 64);
        return SophisticatedCoreCapacity.resolveSlotLimit(original, original, compatibilityLimit);
    }

    @Invoker("canStackBeyondNormal")
    protected abstract boolean stackupup$canStackBeyondNormal(ItemStack stack);

    @Invoker("getBaseSlotLimit")
    protected abstract int stackupup$getBaseSlotLimit();

    @Invoker("getStackSizeMultiplier")
    protected abstract int stackupup$getStackSizeMultiplier();

    @Invoker("getMaxStackSizeFor")
    protected abstract int stackupup$invokeGetMaxStackSizeFor(int slot, ItemStack stack);

    @Override
    public int stackupup$getMaxStackSizeFor(int slot, ItemStack stack) {
        return stackupup$invokeGetMaxStackSizeFor(slot, stack);
    }
}
