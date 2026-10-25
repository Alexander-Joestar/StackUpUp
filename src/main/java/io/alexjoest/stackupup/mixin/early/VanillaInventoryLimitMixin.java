package io.alexjoest.stackupup.mixin.early;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import net.minecraft.entity.item.EntityMinecartContainer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.inventory.InventoryMerchant;
import net.minecraft.tileentity.TileEntityBrewingStand;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityDispenser;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.tileentity.TileEntityShulkerBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 原版 {@code getInventoryStackLimit()I} 普通目标；合成网格和结果槽由单独、按配置装载的
 * {@code VanillaCraftingInventoryLimitMixin} 管理。其余目标仍按编译期显式登记并在容量扩展
 * 关闭或接收对象命中黑名单时保持原 getter 值。
 */
@Mixin({
    TileEntityDispenser.class,
    TileEntityChest.class,
    TileEntityFurnace.class,
    TileEntityBrewingStand.class,
    TileEntityHopper.class,
    TileEntityShulkerBox.class,
    EntityMinecartContainer.class,
    InventoryPlayer.class,
    InventoryBasic.class,
    InventoryMerchant.class
})
abstract class VanillaInventoryLimitMixin {
    @ModifyReturnValue(
        method = VanillaInventoryTargets.METHOD_DESCRIPTOR,
        at = @At("RETURN"),
        require = 0
    )
    private int stackup$replaceCompatibilityLimit(int original) {
        if (!io.alexjoest.stackupup.core.InventoryStackLimitHook.isExpansionEnabled() ||
            !io.alexjoest.stackupup.core.InventoryStackLimitHook.isPrepared() ||
            StackLimitHooks.shouldBypassInventoryStackLimit(this)) {
            return original;
        }
        return StackLimitHooks.getCoreInventoryStackSize(this, original);
    }
}
