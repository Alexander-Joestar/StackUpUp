package io.alexjoest.stackupup.mixin.late.bdlib;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * bdlib 自身 jar 内全部 4 个 {@code BaseInventory} trait 转发体。
 *
 * <p>{@code net.bdew.lib.tile.inventory.BaseInventory} 是 Scala trait：64 只存在于伴生静态 helper
 * {@code BaseInventory$class.getInventoryStackLimit(BaseInventory)I} 的方法体里，接口 {@code BaseInventory}
 * 只有抽象声明。成为该 trait 具体实现者的类由 scalac 生成同签名转发体，方法体是
 * {@code aload_0; invokestatic BaseInventory$class.getInventoryStackLimit; ireturn}——**没有 BIPUSH 64**。
 * {@code InventoryStackLimitTransformer} 只替换目标方法体内自己的 {@code BIPUSH 64}，不跟随静态调用，
 * 也不改写 {@code ACC_STATIC} 方法，因此这些类的广告 getter 会一直是 64；helper 所在的
 * {@code BaseInventory$class} 既不 implements {@code IInventory} 也不在可改写范围内。容量扩展只能在这里做，
 * 这不是 transformer 的漏配。</p>
 *
 * <p>target 集合的来源是**穷举**，不是抽样：对发布 jar `bdlib-1.14.4.1-mc1.12.2.jar` 全量 grep
 * {@code BaseInventory$class}，命中恰好 5 个 class —— helper 自身加下面 4 个转发体，没有多余的残余。
 * 四个转发体分两类形态：</p>
 * <ul>
 *   <li><b>直接实现 trait 的三个类</b>：{@code SimpleInventory}（{@code SimpleInventory.scala:12}）、
 *       {@code DataSlotInventory}（{@code DataSlotInventory.scala:19}）、
 *       {@code InventoryItemAdapter}（{@code InventoryItemAdapter.scala:18}）。</li>
 *   <li><b>抽象类经 trait 混入而成为实现者的一个</b>：{@code net.bdew.lib.power.TileBaseProcessor}
 *       （{@code TileBaseProcessor.scala:18-21}）不是 trait，是 {@code abstract class ... with PersistentInventoryTile
 *       with SidedInventory}；scalac 把这两个 trait 的默认实现合并进它，于是它也获得了自己的
 *       {@code func_70297_j_()} 转发体（{@code javap -p -c} 实证：{@code aload_0; invokestatic
 *       BaseInventory$class.getInventoryStackLimit; ireturn}）。**「trait 实现者」不等于「直接 extends 该 trait
 *       的类」**，漏掉这一形态正是本类最初只登记 3 个 target 的原因。</li>
 * </ul>
 *
 * <p>{@code InventoryTile}/{@code SidedInventory}/{@code PersistentInventoryTile} 本身是 trait（
 * {@code BaseInventory.scala:73}、{@code SidedInventory.scala:16}、{@code PersistentInventoryTile.scala:19}），
 * 不是可注入目标。覆盖范围分层如下，两层都是如实记录的边界而非静默行为：</p>
 * <ul>
 *   <li><b>bdlib 自身 jar 内</b>：4 个转发体全部覆盖。</li>
 *   <li><b>下游 mod（gendustry、ae2stuff 等）</b>：不在本 mixin 范围内。其中不自己声明转发体、直接继承
 *       {@code TileBaseProcessor} 的子类（如 gendustry 的 liquifier/extractor/mproducer）因父类被覆盖而自动生效；
 *       自己再生成转发体的类（如 ae2stuff 的 encoder/grower/inscriber、gendustry 的 apiary）属于未取得源码的
 *       第三方写入面，按 CDR §1.1/§1.4 不纳入，扩展对它们不生效。</li>
 * </ul>
 *
 * <p>安全边界：{@code BaseInventory.setInventorySlotContents}（{@code BaseInventory.scala:39-43}）只做赋值，
 * 不按上限截断；四个 target 都不覆写 setter（{@code TileBaseProcessor} 的 {@code func_70299_a} 同样
 * {@code invokestatic BaseInventory$class.setInventorySlotContents}，{@code javap} 实证）。真实写入不走二次 clamp，
 * 所以抬高这个 getter 不会造成「广告大于真实写入」。bdlib 自己的写入 helper
 * {@code ItemUtils.addStackToSlots}（{@code ItemUtils.scala:56-60}）以 {@code inv.getInventoryStackLimit}
 * 计算可合并量，扩容后同源生效。</p>
 *
 * <p>{@code getInventoryStackLimit()} 是 {@code IInventory} 成员：reobf 过的发布 jar 里真名是
 * {@code func_70297_j_()I}，dev 环境经 SRG&rarr;MCP 反混淆后是 {@code getInventoryStackLimit()I}。
 * {@code remap = false} 让 Mixin 直接按 class 文件的字面名匹配、不查 refmap，因此两个名字都声明；
 * 只写一个会在另一侧静默不命中。{@code require = 0} + {@code @Pseudo} 让类或方法缺失（未装 bdlib、
 * 或版本不再声明该 getter）退化为「不额外扩容」，而不是中断类加载。</p>
 *
 * <p>handler 形状：{@code getInventoryCompatibilityStackSize(receiver, original)} 内部先做
 * receiver 黑名单判定，再走 {@code InventoryStackLimitHook.resolveInventoryStackLimit}（未 prepared 或扩容关闭
 * 时原样返回，且只在 {@code original == 64} 时替换）。所以 handler 里不重复写 bypass 分支——
 * 那会多一次黑名单字符串匹配；显式更小的自身上限（如某子类返回 8）也不受影响。</p>
 */
@Pseudo
@Mixin(
    targets = {
        "net.bdew.lib.tile.inventory.SimpleInventory",
        "net.bdew.lib.data.DataSlotInventory",
        "net.bdew.lib.items.inventory.InventoryItemAdapter",
        "net.bdew.lib.power.TileBaseProcessor"
    },
    remap = false
)
abstract class BdLibInventoryStackLimitMixin {

    @ModifyReturnValue(method = {"func_70297_j_()I", "getInventoryStackLimit()I"}, at = @At("RETURN"), require = 0)
    private int stackupup$expandInventoryStackLimit(int original) {
        return StackLimitHooks.getInventoryCompatibilityStackSize(this, original);
    }
}
