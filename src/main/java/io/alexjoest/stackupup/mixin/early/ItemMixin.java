package io.alexjoest.stackupup.mixin.early;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Item.class)
public abstract class ItemMixin {
    @ModifyReturnValue(
        method = "getItemStackLimit(Lnet/minecraft/item/ItemStack;)I",
        remap = false,
        at = @At("RETURN")
    )
    private int stackupup$applyRules(int original, ItemStack stack) {
        // 基线解析期间（originalBaselineBypassDepth > 0）必须直接返回原始基线，
        // 不得把规则化缓存值泄漏进 resolveOriginalBaseline。
        if (StackLimitHooks.shouldBypassDynamicItemRules()) {
            return original;
        }

        // lookup-first：直呼面（item.getItemStackLimit(stack)）连续调用时复用已解析结果，
        // 免掉重复的规则解析与缓存写入。
        //
        // 守卫不可删：解析窗口内（enteringItemMixin 已置位而 originalBaselineBypassDepth 仍为 0）
        // 若照常 lookup，会用缓存值替换 original——那与原行为相反。原因是两个 ThreadLocal 分工不同：
        // applyDynamicStackLimit 自己看 enteringItemMixin 短路返回 original，而 lookupResolvedItemLimit
        // 只看 originalBaselineBypassDepth、会命中历史值。此守卫保证窗口内行为与原实现逐位一致，
        // 回归用例 ItemMixinLookupFirstTest.resolutionWindow_* 守着它。
        if (!StackLimitHooks.enteringItemMixin.get()) {
            Integer cached = StackLimitHooks.lookupResolvedItemLimit(stack);
            if (cached != null) {
                return cached;
            }
        }

        int resolved = StackLimitHooks.applyDynamicStackLimit(stack, original);
        return StackLimitHooks.cacheResolvedItemLimit(stack, resolved);
    }
}
