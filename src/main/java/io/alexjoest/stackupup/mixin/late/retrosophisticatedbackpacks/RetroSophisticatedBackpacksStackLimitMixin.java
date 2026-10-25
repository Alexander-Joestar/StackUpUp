package io.alexjoest.stackupup.mixin.late.retrosophisticatedbackpacks;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.alexjoest.stackupup.StackLimitHooks;
import io.alexjoest.stackupup.core.InventoryStackLimitHook;
import net.minecraft.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Retro Sophisticated Backpacks 背包库存的容量修复（可选 capacity lane）。
 *
 * <p><b>目标事实（Retro-Sophisticated-Backpacks-1.1.4.jar，CFR 0.152 + javap -p -c 实证）：</b>
 * {@code com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler}
 * 继承 {@code ExposedItemStackHandler}，后者直接 {@code extends net.minecraftforge.items.ItemStackHandler}，
 * 因此库存数组是父类 {@code ItemStackHandler} 的 {@code protected NonNullList<ItemStack> stacks}
 * （非 final）。它是 Kotlin 类，{@code protected int getStackLimit(int slotIndex, ItemStack stack)}
 * 的完整字节码是：
 * <pre>
 *   stacks.get(slotIndex).getMaxStackSize() * wrapper.getTotalStackMultiplier()
 * </pre>
 * 其中 {@code func_77976_d()}（即 {@code ItemStack#getMaxStackSize}）作用于 <b>槽内已有的栈</b>，
 * 不是调用方传入的 {@code stack}。</p>
 *
 * <p><b>缺陷：</b>{@code insertItem} 只读 {@code getStackLimit(slot, stack)}（字节码偏移 50），
 * 从不读 {@code getSlotLimit}。空槽时 {@code stacks.get(slot)} 是 {@code ItemStack.EMPTY}，
 * {@code getMaxStackSize()} 落到 {@code Items.AIR} 的默认上限 64，于是修复前的空槽容量恒为
 * {@code 64 × 倍率}，与传入物品自己的动态规则上限无关。</p>
 *
 * <p><b>缺陷是条件性的，但不是「只有调高配置才发生」。</b>背包的 GUI 广告面是
 * {@code ModularBackpackSlot#func_178170_b}，字节码为 {@code 物品解析上限 × 倍率}；修复前的真实写入是
 * {@code 64 × 倍率}。两侧乘的是<b>同一个</b>倍率、相消，因此违反「广告 ≤ 真实写入」的条件是
 * <b>存在有效（钳制后）上限 > 64 的物品</b>，与倍率无关。</p>
 *
 * <p><b>「默认 64 无缺陷」只在已加载 DSL 规则集时成立。</b>{@code coerceIn(1, maxStackSize)} 位于
 * {@code StackLimitService.resolve()}/{@code evaluate()} 内部
 * （{@code limit/StackLimitService.kt:114}，仅规则非空路径），而 {@code StackLimitHooks.applyDynamicStackLimit}
 * 在 {@code !limitService.hasRules()} 时<b>提前返回</b> {@code resolveOriginalBaseline(...)}
 * （{@code StackLimitHooks.kt:196}），该路径直接返回 {@code stack.item.getItemStackLimit(stack)}、
 * <b>不经钳制</b>。所以空规则集下原生上限 > 64 的物品<b>仍然违反不变量</b>，本 mixin
 * <b>同样修复它</b>——即本 mixin 出箱就有实际作用。</p>
 *
 * <p><b>为什么出箱一定是 0 条规则（完整归因链）：</b>磁盘上其实有<b>两个</b>规则文件。
 * {@code main.su} 为空（{@code RuleFileTemplate.ensureExists}，{@code rules/io/RuleFileTemplate.kt:12}
 * 写入空串）；而 {@code postInit}（{@code StackUpUp.kt:102} → {@code RuleRuntimeCoordinator.syncExampleFiles}
 * → {@code RuleFileExampleTemplate.refreshExample}）写入的 {@code example.su} <b>非空</b>，但它被
 * {@code RuleSourceLocator.kt:79}（{@code file.name != StackUpUpIds.EXAMPLE_RULES_FILE_NAME}）
 * <b>按文件名排除</b>出加载集；同理 {@code example.su.md} 在 {@code :89} 被同名排除，{@code :77}
 * 的 {@code !endsWith(".su.md")} 已先把它挡在 DSL 列表外。故加载集只剩空的 {@code main.su} → 0 条规则。
 * 该前提由 {@code RuleSourceLocatorTest.emptyLoadSetWhenOnlyEmptyMainAndNonEmptyExamplesExist} 守护。</p>
 *
 * <p><b>本 mixin 修好的例子：</b>有效上限为 256 的物品（由规则抬到 256，或空规则集下原生即为 256）——
 * 修复前 GUI 广告 {@code 256 × 倍率} 而真实只收 {@code 64 × 倍率}；修复后两者都是
 * {@code 256 × 倍率}，逐项相等。</p>
 *
 * <p><b>不属于本 mixin 职责的已知缺口：</b>父类 {@code getSlotLimit} 的广告面被 early
 * {@code ForgeItemHandlerLimitMixin} 钩到兼容上限（诊断配置常见 10000），与真实写入的差值属
 * {@code getSlotLimit} 面；本 mixin 按设计不碰 {@code getSlotLimit}，<b>该 gap 不由本 mixin 修复</b>，
 * 仍为已知缺口。</p>
 *
 * <p><b>修复语义（只用返回值，不改写入体）：</b>空槽时容量 = 传入栈的动态上限 × RSB 升级倍率；
 * 非空槽完全保持 RSB 原返回值（槽内存栈上限 × 倍率），因此玩家可见的升级倍率含义不变。既不修改
 * {@code insertItem} 方法体，也不碰 {@code getSlotLimit}。</p>
 *
 * <p><b>为什么不能直接复用 {@code getSlotLimit} 覆盖：</b>RSB 语义是
 * "容量 = 物品堆叠上限 × 升级倍率"，倍率是背包自己的包装器状态，{@code getSlotLimit(int)} 无参
 * 物品上下文、也拿不到倍率参与运算。把 {@code getStackLimit} 直接改成返回 {@code getSlotLimit}
 * 会丢掉倍率，等于把 4 倍升级包的首次插入从 {@code 4 × 上限} 降到 {@code 上限}，是对原模组行为的
 * 回归而不是修复。因此必须保留乘法结构，只替换乘法的左操作数在空槽时的取值。</p>
 *
 * <p><b>C2501 修正：不再 {@code @Shadow} 父类 {@code stacks} 字段（生产环境实证失效）。</b>
 * 旧实现写 {@code @Shadow protected NonNullList<ItemStack> stacks;}，运行期抛
 * {@code InvalidMixinException ... @Shadow field stacks was not located in the target class
 * com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler}
 * （e2ee latest.log:10844-10845 实证）。根因不是类型名，而是 Mixin 的 {@code @Shadow} <b>字段</b>
 * 解析只看目标类<b>自身声明</b>的字段：{@code TargetClassContext.findAliasedField}
 * （生产实际版本 0.8.7，即 {@code mixinbooter-11.17.jar} 内嵌版本，见 {@code run/obfuscated/logs/latest.log:33}
 * 的 {@code Subsystem Version=0.8.7}）只遍历 {@code classNode.fields}；0.8.5 的同一方法范围相同，
 * 0.8.7 只是把该逻辑挪进带 {@code boolean} 参数的私有重载并新增 {@code mixinFields} 回退，
 * 回退集合是 mixin 自己的字段、仍不含父类。
 * 回落路径 {@code MixinTargetContext.findRemappedField} 同样只调 {@code findAliasedField}。
 * {@code stacks} 声明在父类 {@code net.minecraftforge.items.ItemStackHandler}
 * （{@code javap -p} 实证该父类才有 {@code protected NonNullList<ItemStack> stacks}，目标类没有），
 * 因此无论描述符写成什么形态都找不到，把描述符改成 obf 侧形态不能修复本缺陷。</p>
 *
 * <p><b>替代取值（公开 API，无 shadow）：</b>改为经 Forge 公开接口
 * {@code IItemHandler#getStackInSlot(int)} 读槽内栈。该方法是 {@code ItemStackHandler} 的实现
 * （{@code javap -c} 实证字节码为 {@code validateSlotIndex(index); return stacks.get(index);}），
 * 与旧 {@code @Shadow} 读到的是<b>同一个</b> {@code NonNullList} 元素、同一对象引用，因此取商逻辑与
 * 结果逐字不变。<b>并且绕过描述符问题：</b>引用的是 Forge 接口方法（{@code getStackInSlot} 不在
 * MCP/SRG 映射表内，reobf 不改名），只有返回类型 {@code ItemStack} 参与重映射，不再需要写出
 * {@code NonNullList} 的类型描述符。</p>
 *
 * <p><b>为什么不 {@code @Shadow} 倍率字段（{@code BackpackWrapper} 类型）：</b>该类型不在编译类路径上。
 * RSB 没有 Maven 坐标（{@code gradle/libs.versions.toml} 无任何 RSB 条目，不像 AE2 有
 * {@code appeng:ae2-uel} 走 {@code compileOnly}），它只以 {@code local-dev-mods/*.jar} 形式存在，
 * 而 {@code local-dev-mods} 被 {@code .gitignore} 排除、干净检出与 worktree 中都不存在，任何引用
 * {@code com.cleanroommc.retrosophisticatedbackpacks.capability.BackpackWrapper} 的源文件都会在
 * 无本地 jar 的检出上编译失败。用 {@code Object} 顶替类型同样不行：Mixin 校验 {@code @Shadow}
 * 字段 descriptor，{@code Ljava/lang/Object;} 与 {@code Lcom/...BackpackWrapper;} 不匹配会直接报
 * {@code @Shadow field ... was not located in the target class}。因此倍率不读字段，而是从 RSB 自己
 * 的乘法结果里取商（见下）。</p>
 *
 * <p><b>倍率如何精确取得（取商，不硬编码）：</b>目标方法原值就是
 * {@code baseline(槽内栈) × multiplier}。分子 {@code original} 与除数 {@code storedBaseline}
 * 来自对<b>同一个</b> {@code stacks.get(slot)} 的同一次求值，因此
 * {@code original == storedBaseline × multiplier} 是代数恒等，<b>与基线具体取值无关</b> ——
 * 基线是 64（空槽经 {@code ItemStack#getItem()} 得到 {@code Items.AIR}）还是别的值，商都等于倍率。
 * 本项目 {@code ItemStackMixin}/{@code ItemMixin} 对空栈不做规则改写
 * （{@code StackContextResolver.fromStack} 对 {@code stack.isEmpty} 返回 null，
 * {@code applyDynamicStackLimit} 落回传入的 baseLimit），这只说明「当前基线恰好是 64」，
 * <b>不是本方案的前提</b>。这样取倍率不需要知道 {@code wrapper} 的类型，也不需要写死 64。
 * C2501 改动只换了「怎么读到槽内栈」这一层，<b>分子与除数仍取自同一次槽内求值</b>，故该恒等式与其
 * 下的全部边界结论不变。</p>
 *
 * <p><b>真实失效条件：RSB 自身 {@code imul} 的 int 溢出（两个不同界限，不可并列）。</b>
 * 取商成立依赖 {@code original} 确实是 {@code baseline × multiplier} 的真积。RSB 用 {@code imul}
 * 计算，乘积超过 {@code Int.MAX} 时回绕，{@code original} 不再是真积。按 {@code baseline = 64}：</p>
 * <ul>
 *   <li><b>溢出起点</b> {@code multiplier > Int.MAX / 64}（约 3355 万倍，{@code 33554431} 仍安全、
 *       {@code 33554432} 回绕为 {@code -2147483648}）：此时为<b>负向</b>回绕，被
 *       {@code original <= 0} 的保守分支兜住，不产生错值。</li>
 *   <li><b>首个无保护的正向回绕</b> {@code multiplier = 2^26 + 1 = 67108865}（约 6710 万倍）：
 *       {@code imul} 得 {@code 64}（正数），商算成 {@code 1}，错且不被任何分支保护。</li>
 * </ul>
 * <p>两档都远超现实升级包量级，因此不为此增加防御代码，仅在此如实登记边界。详见 CDR §3.15。</p>
 */
@Pseudo
@Mixin(targets = "com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler", remap = false)
abstract class RetroSophisticatedBackpacksStackLimitMixin {

    @ModifyReturnValue(
        method = "getStackLimit(ILnet/minecraft/item/ItemStack;)I",
        at = @At("RETURN"),
        require = 0
    )
    private int stackupup$useOfferedLimitForEmptySlot(int original, int slotIndex, ItemStack offered) {
        // fail-closed 容量门：扩容关闭 / 策略未就绪 / 黑名单命中时完全保持 RSB 原行为。
        // 这里不能用 StackLimitHooks.getInventoryCompatibilityStackSize(...)：它会把原值替换成兼容上限，
        // 从而丢掉 RSB 的升级倍率（本 mixin 的全部意义就是保留该乘法结构），因此显式内联同一判定。
        if (!InventoryStackLimitHook.isExpansionEnabled()
            || !InventoryStackLimitHook.isPrepared()
            || StackLimitHooks.shouldBypassInventoryStackLimit(this)) {
            return original;
        }
        // 传入空栈时 RSB 自己的原值就是空槽基线（EMPTY -> Items.AIR -> 64）× 倍率，无从判断目标物品，
        // 原样返回，避免拿 EMPTY 去算。
        if (offered.isEmpty()) {
            return original;
        }

        // 经 Forge 公开接口读槽内栈（父类 ItemStackHandler#getStackInSlot 实现即 stacks.get(index)），
        // 与旧 @Shadow stacks 读到同一元素；不用 @Shadow 是因为该字段声明在父类而非目标类。
        ItemStack stored = ((IItemHandler) (Object) this).getStackInSlot(slotIndex);
        // 非空槽：完全保留 RSB 原语义（槽内同类栈上限 × 倍率），不改变升级倍率含义。
        if (!stored.isEmpty()) {
            return original;
        }

        // 空槽：RSB 原值 = 64 × multiplier。用同一操作数取商得到精确倍率；任何异常形态都保守返回原值。
        int storedBaseline = stored.getMaxStackSize();
        if (storedBaseline <= 0 || original <= 0 || original % storedBaseline != 0) {
            return original;
        }
        int multiplier = original / storedBaseline;
        if (multiplier <= 0) {
            return original;
        }

        // 传入栈的动态上限 × RSB 升级倍率，与「槽内已有同种物品」时的容量连续。
        int offeredLimit = offered.getMaxStackSize();
        if (offeredLimit <= 0) {
            return original;
        }
        return offeredLimit * multiplier;
    }
}
