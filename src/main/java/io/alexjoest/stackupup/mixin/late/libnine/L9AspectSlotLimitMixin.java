package io.alexjoest.stackupup.mixin.late.libnine;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * libnine `L9AspectSlot` 的容量单一事实源是无参 `getSlotLimit()I`，不是 Forge
 * `IItemHandler#getSlotLimit(I)I`。
 *
 * <p>源码（libnine 1.2.2，
 * `src/main/java/io/github/phantamanta44/libnine/capability/impl/L9AspectSlot.java`）：
 * `getSlotLimit(int)`（:104-107）方法体只是 `return getSlotLimit();`，字面量 64 在无参
 * `getSlotLimit()I`（:109-111）。三条消费者都读同一个无参 getter——`setStackInSlot(ItemStack)`
 * 的写入后 clamp（:46-55）、`insertItem(ItemStack, boolean)` 的空槽/合并容量（:66-70、:72-80）、
 * 以及 capability 侧广告（`getSlotLimit(int)`）。因此改这一个点同时抬高广告值与真实写入上限，
 * 满足「广告容量不高于真实写入容量」。子类 `L9AspectSlot.Observable`（:148-187）只覆写
 * setter/insert/extract，不覆写 getter，继承本补丁。</p>
 *
 * <p>为什么不用 ASM：`InventoryStackLimitTransformer#isItemHandlerMethod`
 * （`core/InventoryStackLimitTransformer.java:148-150`）只认 `getSlotLimit` 的 `(I)I`
 * descriptor，且只替换方法体里的 `BIPUSH 64`。`L9AspectSlot` 的 `(I)I` 是纯转发体、不含字面
 * 量，字面量位于不受支持的 `()I` 重载，所以现有窄 ASM 按源码可确定无法覆盖此类。</p>
 *
 * <p>`remap = false`：目标与成员都是第三方 mod 自有名字，两者都不进入 MCP/SRG 映射。无参
 * `getSlotLimit()I` 是 mod 自带重载，不是 Forge `IItemHandler` 成员覆写，生产 jar 里同样叫这个名字。
 * 适配门由 `StackLimitHooks.getInventoryCompatibilityStackSize(this, original)` 承担：扩容开关、
 * prepared 状态与 owned-package 黑名单都在该 hook 内判定，关闭或命中黑名单时返回原值 64，
 * 失败方向安全。`require = 0` 让缺少该类的 libnine 版本退化成「不额外扩容」而不是启动中断。
 * 与 `actuallyadditions` 的 `TileEntityInventoryBaseMixin` 同构。</p>
 *
 * <p>为什么还要与 127 取小：libnine 自己的字节序列化通道用<b>有符号单字节</b>写数量——
 * `ByteUtils$Writer#writeItemStack`（`util/data/ByteUtils.java:121`）是
 * `writeByte((byte)stack.getCount())`，`ByteUtils$Reader#readItemStack`（:271-273）是
 * `byte amount = readByte()` 后直接 `new ItemStack(item, amount, meta)`。`L9AspectSlot#serBytes`
 * （:114-120）正好走这条路径，且它不是死代码：`ISerializable` + `@AutoSerialize`（`sync` 默认
 * true，`DataSerialization.java:103-141` 反射收集）会让 `serBytes` 被 sync 包触发。于是 65..127
 * 可无损往返，128..255 写成负 byte、客户端读回负数或 0，>255 按低 8 位截断——都是数据损坏。
 * 127 是有符号 byte 的无损上界；它已突破原版 64、达到本 patch 的目标，再高必须改 libnine 的线
 * 格式，blast radius 覆盖全部 libnine 消费者，不在本次范围。因此这里取
 * `min(兼容上限, 127)`，以「不超过真实可序列化容量」维护容量不变量。</p>
 *
 * <p>未覆盖（已在 CDR §3.14 登记为已知缺口）：其余直接用 `ByteUtils` 序列化物品栈的 libnine
 * 消费者（如 `L9AspectInventory.java:126`）不在本 mixin 的 127 约束内，它们的上限仍由各自
 * getter 决定；本 mixin 只约束 `L9AspectSlot`。</p>
 */
@Pseudo
@Mixin(targets = "io.github.phantamanta44.libnine.capability.impl.L9AspectSlot", remap = false)
abstract class L9AspectSlotLimitMixin {

    /** libnine `ByteUtils` 用有符号 byte 写物品数量，127 是能无损往返的最大值。 */
    @Unique
    private static final int BYTE_SAFE_LIMIT = 127;

    @ModifyReturnValue(method = "getSlotLimit()I", at = @At("RETURN"), require = 0)
    private int stackupup$expandAspectSlotLimit(int original) {
        return Math.min(StackLimitHooks.getInventoryCompatibilityStackSize(this, original), BYTE_SAFE_LIMIT);
    }
}
