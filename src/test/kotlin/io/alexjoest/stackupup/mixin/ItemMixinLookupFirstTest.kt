package io.alexjoest.stackupup.mixin

import io.alexjoest.stackupup.StackLimitHooks
import io.alexjoest.stackupup.StackUpUpConfig
import io.alexjoest.stackupup.limit.OreDictIndex
import io.alexjoest.stackupup.limit.RuleRuntime
import io.alexjoest.stackupup.mixin.early.ItemMixin
import io.alexjoest.stackupup.rules.compile.RuleCompiler
import io.alexjoest.stackupup.rules.compile.RuleSnapshot
import net.minecraft.init.Bootstrap
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.util.ResourceLocation
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * `ItemMixin` lookup-first 的行为护栏。
 *
 * 被测对象是 Mixin handler 本身：通过反射直接调用 `stackupup$applyRules`，
 * 因此覆盖真实 handler + 真实 `StackLimitHooks` 调用面（Mixin 是否成功应用属于结构检查，另有用例）。
 *
 * **有效性证据（变异验证）**：把 `ItemMixin` 中 `!StackLimitHooks.enteringItemMixin.get()`
 * 守卫改成恒真（= 裸照抄 ItemStackMixin 的 lookup 写法），
 * `resolutionWindow_shouldNotHitCacheWhileEnteringItemMixinIsSet` 立即 FAILED；
 * 恢复守卫后本类 4/4 PASS。说明该用例真正守着"解析窗口内用缓存值替换 original"这个缺陷，
 * 不是空断言。
 */
class ItemMixinLookupFirstTest {
    private var previousMaxStackSize: Int = 64

    @BeforeEach
    fun setUp() {
        previousMaxStackSize = StackUpUpConfig.maxStackSize
        StackUpUpConfig.maxStackSize = 10240
        Bootstrap.register()
        // 换成全新服务实例 = 内容键缓存整体清空，避免依赖其他用例的残留状态。
        RuleRuntime.replaceSnapshot(RuleSnapshot(version = 0L, rules = emptyList()))
        RuleRuntime.replaceOreDictIndex(OreDictIndex.fromStackLoader { emptySet() })
    }

    @AfterEach
    fun tearDown() {
        StackUpUpConfig.maxStackSize = previousMaxStackSize
        StackLimitHooks.enteringItemMixin.remove()
        // 快照替换 = 内容键缓存整体失效，保证用例之间互不污染。
        RuleRuntime.replaceSnapshot(RuleSnapshot(version = 0L, rules = emptyList()))
        RuleRuntime.replaceOreDictIndex(OreDictIndex.fromStackLoader { emptySet() })
    }

    @Test
    fun cacheHit_shouldReturnCachedLimitWithoutResolvingOriginalBaseline() {
        val item = CountingItem("item_mixin_cache_hit", BASELINE_LIMIT)
        val stack = item.stack()

        StackLimitHooks.cacheResolvedItemLimit(stack, CACHED_LIMIT)
        val result = invokeHandler(original = BASELINE_LIMIT, stack = stack)

        assertEquals(CACHED_LIMIT, result, "缓存命中时必须直接返回已解析值")
        assertEquals(0, item.baselineCalls, "缓存命中时不得进入 applyDynamicStackLimit（其必经 resolveOriginalBaseline）")
        assertEquals(CACHED_LIMIT, StackLimitHooks.lookupResolvedItemLimit(stack), "命中路径不得覆写缓存")
    }

    @Test
    fun cacheMiss_shouldBehaveLikeApplyThenCache() {
        val item = CountingItem("item_mixin_cache_miss", BASELINE_LIMIT)
        installRule("*2", "item = stackupup_test:item_mixin_cache_miss -> *2")
        val stack = item.stack()

        val fromHandler = invokeHandler(original = BASELINE_LIMIT, stack = stack)

        // 原实现 = applyDynamicStackLimit(...) 后立刻 cacheResolvedItemLimit(...)，
        // 用同内容的新实例独立复算作为对照值。
        val referenceStack = item.stack()
        val reference = StackLimitHooks.cacheResolvedItemLimit(
            referenceStack,
            StackLimitHooks.applyDynamicStackLimit(referenceStack, BASELINE_LIMIT),
        )

        assertEquals(2 * BASELINE_LIMIT, reference, "对照值应为基线 $BASELINE_LIMIT 经 *2 规则解析")
        assertEquals(reference, fromHandler, "缓存未命中时行为必须与原实现一致")
        // handler 解析一次 + 对照复算一次
        assertEquals(2, item.baselineCalls, "每次未命中解析只读一次原始基线")
        assertEquals(reference, StackLimitHooks.lookupResolvedItemLimit(stack), "未命中解析结果必须回写缓存")
    }

    @Test
    fun bypassState_shouldReturnOriginalEvenWhenCacheHoldsRuleValue() {
        val item = CountingItem("item_mixin_bypass", BASELINE_LIMIT)
        val stack = item.stack()

        StackLimitHooks.cacheResolvedItemLimit(stack, CACHED_LIMIT)
        // 原版基线解析窗口内 originalBaselineBypassDepth > 0，
        // CountingItem 在该窗口里回采 handler 的返回值。
        val baseline = StackLimitHooks.resolveOriginalBaseline(stack)

        assertEquals(BASELINE_LIMIT, baseline, "旁路状态下的原始基线不得被缓存值污染")
        assertEquals(BASELINE_LIMIT, item.handlerResultInsideBypass, "旁路状态下 handler 必须直接返回 original")
    }

    @Test
    fun resolutionWindow_shouldNotHitCacheWhileEnteringItemMixinIsSet() {
        // enteringItemMixin=true 且 originalBaselineBypassDepth==0 的窗口：
        // applyDynamicStackLimit 在此短路返回 original，而 lookupResolvedItemLimit
        // 只检查原版基线旁路深度 —— 直接照抄 ItemStackMixin 的写法会在这里返回缓存值。
        val item = CountingItem("item_mixin_window", BASELINE_LIMIT)
        val stack = item.stack()

        StackLimitHooks.cacheResolvedItemLimit(stack, CACHED_LIMIT)
        // 前提：窗口外 lookup 确实会命中，说明下面的差异来自窗口守卫而不是空缓存。
        assertEquals(CACHED_LIMIT, StackLimitHooks.lookupResolvedItemLimit(stack))

        StackLimitHooks.enteringItemMixin.set(true)
        val result = try {
            // 先把危险本身记录下来：窗口内 lookupResolvedItemLimit 仍会命中历史缓存值
            // （它只检查 originalBaselineBypassDepth），这就是不能直接照抄 ItemStackMixin 的原因。
            assertEquals(
                CACHED_LIMIT,
                StackLimitHooks.lookupResolvedItemLimit(stack),
                "缺陷前提：窗口内裸 lookup 会返回历史缓存值，而 applyDynamicStackLimit 会返回 original",
            )
            invokeHandler(original = BASELINE_LIMIT, stack = stack)
        } finally {
            StackLimitHooks.enteringItemMixin.remove()
        }

        assertEquals(BASELINE_LIMIT, result, "窗口内必须返回 original，不得命中历史缓存值")
        // 与原实现一致：窗口内 applyDynamicStackLimit 短路，不重复解析原始基线。
        assertEquals(0, item.baselineCalls, "窗口内不得重新解析原始基线")
        // 原实现同样会在该窗口把 original 写回缓存，这里确认 lookup-first 没有改变这一点。
        assertEquals(BASELINE_LIMIT, StackLimitHooks.lookupResolvedItemLimit(stack), "缓存回写语义与原实现一致")
    }

    private fun installRule(label: String, line: String) {
        RuleRuntime.replaceSnapshot(
            RuleSnapshot(version = 90L, rules = listOf(RuleCompiler.compileLine(line, 1))),
        )
        RuleRuntime.replaceOreDictIndex(OreDictIndex.fromStackLoader { emptySet() })
        check(label.isNotBlank())
    }

    private fun invokeHandler(original: Int, stack: ItemStack): Int = invokeApplyRules(original, stack)

    /**
     * 可观测 Item：统计 `getItemStackLimit(ItemStack)`（原始基线来源）被解析的次数，
     * 并在原版基线旁路窗口内回采 handler 的返回值。
     */
    private class CountingItem(itemId: String, private val limit: Int) {
        var baselineCalls: Int = 0
        var handlerResultInsideBypass: Int? = null

        val item: Item = object : Item() {
            override fun getItemStackLimit(stack: ItemStack): Int {
                baselineCalls++
                if (StackLimitHooks.shouldBypassDynamicItemRules()) {
                    handlerResultInsideBypass = invokeApplyRules(limit, stack)
                }
                return limit
            }
        }.setRegistryName(ResourceLocation("stackupup_test", itemId))

        fun stack(): ItemStack = ItemStack(item, 1, 0)
    }

    /** `ItemMixin` 无抽象成员，取一个具体子类实例作为反射 receiver。 */
    private class ItemMixinProbe : ItemMixin()

    companion object {
        private const val BASELINE_LIMIT = 64
        private const val CACHED_LIMIT = 512

        private val probeInstance: ItemMixin = ItemMixinProbe()

        private fun invokeApplyRules(original: Int, stack: ItemStack): Int {
            val method = ItemMixin::class.java.getDeclaredMethod(
                "stackupup\$applyRules",
                Int::class.javaPrimitiveType,
                ItemStack::class.java,
            )
            method.isAccessible = true
            return method.invoke(probeInstance, original, stack) as Int
        }
    }
}
