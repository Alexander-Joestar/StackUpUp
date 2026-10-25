package io.alexjoest.stackupup.mixin.early;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.SlotItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * SlotItemHandler 只保留自洽的 simulate 基广告（T3 收敛）。
 *
 * <p>按 T2a 登记表（docs/agent/t2a-容量站点登记表.md §2.2）逐方法判定：
 *
 * <ul>
 *   <li>getSlotStackLimit()I：转发。广告转发自 itemHandler.getSlotLimit(index)
 *       （SlotItemHandler.java:107-110），handler 侧才是真实容量来源；T3 已移除其独立动态上限注入
 *       （原 Math.max(original, compat) 会把槽位广告抬到 handler 真实上限之上），槽位上限自然跟随
 *       handler 侧真实来源（如 ItemStackHandler 被 ForgeItemHandlerLimitMixin 提升）。</li>
 *   <li>getItemStackLimit(ItemStack)I：自洽。广告值由 handler 侧 insertItem(..., true) simulate 求得
 *       （SlotItemHandler.java:118-134），与写入面同源，再由 resolveItemHandlerSlotLimit 按
 *       min(slotLimit, itemLimit) 收敛，保留。</li>
 * </ul>
 *
 * <p><b>C2501 修正一：不再 {@code @Shadow} 槽位上限。</b>旧实现写
 * {@code @Shadow public abstract int getSlotStackLimit();}。该名字只是 dev（MCP）环境的真名，生产运行时是
 * SRG 名 {@code func_75219_a}（e2ee latest.log 的栈帧实证运行期用 SRG 名，如
 * {@code AdvancementManager.func_192779_a}）；{@code remap = false} 让 Mixin 按字面名匹配且不查 refmap，
 * 于是 {@code @Shadow} 永不命中，整个 mixin 在类加载期抛 {@code InvalidMixinException ... @Shadow method
 * getSlotStackLimit()I ... was not located in the target class}，注入全部失效
 * （e2ee latest.log:4864-4865 实证）。现改为经父类静态类型 {@code Slot} 调用
 * {@code getSlotStackLimit()}：不写 {@code @Shadow}，reobf 会把该引用正常重映射为
 * {@code Slot.func_75219_a}，虚分派仍落在 {@code SlotItemHandler} 的覆写上，取值与旧 {@code @Shadow}
 * 逐字等价（该覆写体就是 {@code itemHandler.getSlotLimit(index)}，javap -c 实证）。cast 目标刻意写父类
 * {@code Slot} 而非目标类自身：{@code net.minecraft.inventory.Slot} 在 SRG 映射表内，引用可被 reobf 正确
 * 重命名，且这是既有 {@code SlotLimitMixin}/{@code ContainerMixin} 同一写法。{@code remap = false} 只影响
 * 注解里的成员选择器与 {@code @Shadow} 解析，不影响方法体里的引用重映射（reobf 产物
 * {@code RftoolsStorageScannerLimitMixin} 体内即 {@code IInventory.func_70297_j_}，同证）。</p>
 *
 * <p><b>C2501 修正二：成员选择器声明 MCP 与 SRG 双名。</b>{@code getItemStackLimit} 同样是 MC 覆写，
 * 生产运行时真名是 {@code func_178170_b}。{@code remap = false} 不做 refmap 转换，故两个名字都声明，
 * 与 {@code RftoolsStorageScannerLimitMixin}/{@code BdLibInventoryStackLimitMixin} 同型。每个命名空间里
 * 只有一个名字能命中（dev 只有 MCP 名、生产只有 SRG 名），不会重复注入；Mixin 的回调计数在全部解析到的
 * 目标方法上汇总，因此 {@code require = 1} 表示「至少一个名字必须命中，否则 mixin 失败」。刻意不用
 * {@code require = 0}：那会让两侧都不命中时静默退化为 no-op，正是本次要消除的失效形态。</p>
 */
@Mixin(value = SlotItemHandler.class, remap = false)
public abstract class SlotItemHandlerMixin {

    @ModifyReturnValue(
        method = {"getItemStackLimit", "func_178170_b"},
        at = @At("RETURN"),
        require = 1
    )
    private int stackupup$resolveItemAwareLimit(int original, ItemStack stack) {
        Slot self = (Slot) (Object) this;
        return StackLimitHooks.resolveItemHandlerSlotLimit(
            stack,
            original,
            self.getSlotStackLimit()
        );
    }
}
