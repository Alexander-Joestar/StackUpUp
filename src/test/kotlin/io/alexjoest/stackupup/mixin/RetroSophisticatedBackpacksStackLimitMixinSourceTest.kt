package io.alexjoest.stackupup.mixin

import io.alexjoest.stackupup.bootstrap.StackUpUpMixinConnector
import io.alexjoest.stackupup.core.InventoryStackLimitHook
import io.alexjoest.stackupup.core.resetInventoryExpansionForTesting
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Retro Sophisticated Backpacks 背包容量 mixin 的登记与源/字节码结构检查（**结构检查，非行为验证**）。
 *
 * 背景：RSB 的 `BackpackItemStackHandler#getStackLimit(int, ItemStack)` 字节码是
 * `stacks.get(slot).getMaxStackSize() * wrapper.getTotalStackMultiplier()`，`getMaxStackSize()` 作用于
 * **槽内已有栈**。空槽时槽内是 `EMPTY` → `Items.AIR` → 64，于是修复前空槽容量恒为 `64 × 倍率`，
 * 与传入物品的动态规则上限无关；而 `insertItem` 只读 `getStackLimit`、从不读 `getSlotLimit`。
 *
 * 实际违反「广告 ≤ 真实写入」是**条件性**的：GUI 广告面
 * `ModularBackpackSlot#func_178170_b` 是 `传入物品解析上限 × 倍率`，两侧都乘同一个倍率、相消，
 * 所以判据是**存在有效（钳制后）上限 > 64 的物品**，与倍率无关。
 *
 * 「默认 64 无缺陷」**只在已加载 DSL 规则集时**成立：`coerceIn(1, maxStackSize)` 在
 * `StackLimitService.resolve()/evaluate()` 内部（仅规则非空路径）；规则集为空时
 * `StackLimitHooks.applyDynamicStackLimit` 提前返回原生上限（`StackLimitHooks.kt:196`）不经钳制，
 * 原生上限 > 64 的物品仍违反不变量，本 mixin 同样修复它。修复后两侧逐项相等
 * （有效上限 256 的物品 → 广告与真实写入都是 `256 × 倍率`）。
 *
 * **为什么出箱是 0 条规则（不是「目录里没有规则文件」）**：磁盘上有两个规则文件——空的 `main.su`
 * （`RuleFileTemplate.kt:12` 写空串）和非空 `example.su`（`postInit` 经
 * `RuleRuntimeCoordinator.syncExampleFiles` → `RuleFileExampleTemplate.refreshExample` 写入）；
 * 后者被 `RuleSourceLocator.kt:79` 按文件名排除，`example.su.md` 在 `:89` 同样排除，
 * 故加载集只剩空的 `main.su`。该前提由
 * `RuleSourceLocatorTest.emptyLoadSetWhenOnlyEmptyMainAndNonEmptyExamplesExist` 守护。
 *
 * **这些断言只能验证「声明形状」，验证不了运行时是否真的命中。** 目标类来自 `local-dev-mods/`
 * （`.gitignore` 排除，不进版本库），CI/干净检出上没有 RSB jar 可供探测，因此「注入是否命中」
 * 「容量是否守恒」在结构测试里一律是 UNKNOWN；真实验证需实机放入 >64 物品观察背包容量。
 */
class RetroSophisticatedBackpacksStackLimitMixinSourceTest {
    @BeforeEach
    fun resetExpansionBeforeTest() {
        resetInventoryExpansionForTesting()
    }

    @AfterEach
    fun resetExpansionAfterTest() {
        resetInventoryExpansionForTesting()
    }

    @Test
    fun capacityConfig_shouldDeclareOnlyTheBackpackHandlerMixin() {
        val configPath = Paths.get("src/main/resources", CAPACITY_CONFIG)
        assertTrue(Files.isRegularFile(configPath), "capacity late 配置必须存在：$CAPACITY_CONFIG")

        val config = String(Files.readAllBytes(configPath), Charsets.UTF_8)
        assertEquals(PACKAGE, jsonString(config, "package"), "package 必须指向 RSB mixin 包")
        assertEquals("\${refmap}", jsonString(config, "refmap"), "必须声明 refmap 占位符（打包契约）")
        assertEquals("false", jsonScalar(config, "required"), "可选 mod 配置必须 required=false")
        assertEquals("@env(DEFAULT)", jsonString(config, "target"), "不得收窄到 CLIENT 或 SERVER")
        assertEquals("JAVA_8", jsonString(config, "compatibilityLevel"), "compatibilityLevel 与其余配置一致")
        assertEquals(
            listOf(MIXIN_CLASS),
            jsonStringArray(config, "mixins"),
            "capacity 配置只允许登记 RSB 背包容量 mixin",
        )
    }

    @Test
    fun mixinSource_shouldInjectOnlyGetStackLimitWithPseudoAndRequireZero() {
        val source = readSource()

        assertTrue(source.contains("@Pseudo"), "RSB 缺失时目标类不在编译类路径，必须 @Pseudo 跳过")
        assertTrue(source.contains("remap = false"), "mod 类成员不做映射重写")
        assertTrue(
            source.contains("targets = \"com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler\""),
            "目标必须是 BackpackItemStackHandler",
        )
        assertTrue(source.contains("@ModifyReturnValue"), "只改返回值，不做控制流接管")
        assertTrue(source.contains("require = 0"), "目标缺失/改名时必须静默降级为 RSB 原行为")

        // 注入目标：完整 descriptor，且方法名是 mod 自有名（不是 MC 覆写，无需 SRG 双名）。
        assertTrue(
            source.contains("method = \"getStackLimit(ILnet/minecraft/item/ItemStack;)I\""),
            "必须用完整 descriptor 锁定唯一重载",
        )
        assertEquals(1, Regex("@ModifyReturnValue").findAll(source.codeOnly()).count(), "只允许一个注入点")

        // 不碰写入体与槽位上限 getter。这里必须只看代码：类注释会引用 insertItem/getSlotLimit 做解释，
        // 直接对全文断言会假绿（注释里有关键词 ≠ 代码里有注入）。
        val code = source.codeOnly()
        assertFalse(code.contains("@Redirect"), "不得新增 @Redirect")
        assertFalse(code.contains("@Overwrite"), "不得使用 @Overwrite")
        assertFalse(code.contains("@Inject"), "不得改写方法体")
        assertFalse(code.contains("@ModifyExpressionValue"), "不得把注入点绑到 MC 成员调用（SRG/MCP 双名坑）")
        assertFalse(code.contains("insertItem"), "不得修改 insertItem 方法体")
        assertFalse(code.contains("getSlotLimit"), "不得覆盖 getSlotLimit（会丢掉 RSB 升级倍率语义）")
    }

    @Test
    fun mixinSource_shouldShadowParentStacksFieldWithoutTypeDependencyOnBackpackWrapper() {
        val source = readSource()
        val code = source.codeOnly()

        // stacks 是 Forge ItemStackHandler 的 protected 字段（javap -v 实证非 final），可安全 shadow；
        // 显式写 remap = false 表明不做映射重写（Forge 类不参与 MC 混淆）。
        assertTrue(code.contains("NonNullList<ItemStack> stacks"), "必须 shadow 父类 stacks 字段以读槽内栈")
        assertTrue(code.contains("@Shadow"), "读槽内栈需要 @Shadow")

        // 关键：不得依赖 BackpackWrapper 类型。RSB 无 Maven 坐标、只存在于 gitignore 的 local-dev-mods，
        // 引用该类型会让无本地 jar 的检出直接编译失败；用 Object 顶替又会被 Mixin 的 shadow descriptor
        // 校验拒绝。倍率因此走「从 RSB 自己的乘法结果取商」而非字段读取。
        assertFalse(code.contains("BackpackWrapper"), "不得引用 BackpackWrapper 类型（编译期不可解析）")
        assertFalse(code.contains("@Final"), "stacks 在父类不是 final，加 @Final 会被 Mixin 校验拒绝")

        // 取商实现的结构标记：除数来自槽内栈的 getMaxStackSize，且整除失败时保守返回。
        assertTrue(code.contains("storedBaseline"), "必须用槽内栈基线作除数（与 RSB 同一操作数）")
        assertTrue(code.contains("original % storedBaseline != 0"), "整除失败必须命中保守分支")
        assertTrue(code.contains("multiplier"), "必须从 RSB 原值取商得到倍率")
        assertTrue(code.contains("offered.getMaxStackSize()"), "空槽容量以传入栈的动态上限为基础")
        assertFalse(code.contains("* 64"), "不得硬编码 64 作基线")
    }

    @Test
    fun mixinSource_shouldKeepFailClosedCapacityGateAndNonEmptySlotSemantics() {
        val source = readSource()
        val code = source.codeOnly()

        // fail-closed 门：扩容关闭 / 策略未就绪 / 黑名单命中 → 原样返回。
        assertTrue(code.contains("InventoryStackLimitHook.isExpansionEnabled()"), "必须尊重扩容开关")
        assertTrue(code.contains("InventoryStackLimitHook.isPrepared()"), "必须在策略未就绪时退出")
        assertTrue(code.contains("shouldBypassInventoryStackLimit("), "必须尊重容量黑名单")
        assertFalse(
            code.contains("StackLimitHooks.getInventoryCompatibilityStackSize("),
            "不得用兼容上限替换返回值（会丢掉 RSB 升级倍率）",
        )

        // 非空槽必须原样返回 original，否则会改变玩家可见的升级倍率含义。
        assertTrue(code.contains("return original;"), "非空槽/保守分支必须原样返回")
        assertTrue(code.contains("stored.isEmpty()"), "必须按槽内栈是否为空分支")
        assertTrue(code.contains("offered.isEmpty()"), "传入空栈时不得参与运算")
    }

    @Test
    fun mixinCapacity_shouldBeRegisteredAsOptionalCapacityModuleOnly() {
        val connector = StackUpUpMixinConnector()

        assertTrue(
            connector.capacityModules.any { it.config == CAPACITY_CONFIG && it.modId == MOD_ID },
            "RSB capacity 配置必须以 modid=$MOD_ID 登记在 connector capacity 模块表",
        )
        assertFalse(
            (connector.modules + connector.classicModules).any { it.config == CAPACITY_CONFIG },
            "不得登记为 ordinary late 模块（容量 lane 之外）",
        )
        assertTrue(
            connector.shouldQueue(CAPACITY_CONFIG, { it == MOD_ID }, connector.capacityModules),
            "modid=$MOD_ID 存在时配置应入队",
        )
        assertFalse(
            connector.shouldQueue(CAPACITY_CONFIG, { false }, connector.capacityModules),
            "modid 缺失时配置应跳过",
        )
    }

    @Test
    fun mixinCapacity_shouldRespectExpansionSwitchConflictsAndBlacklist() {
        val connector = StackUpUpMixinConnector()

        // 扩容关闭：capacity lane 整体不入队。
        InventoryStackLimitHook.configureExpansionEnabled(false)
        val disabled = mutableListOf<String>()
        connector.connectLate(emptyList(), { true }) { disabled += it }
        assertFalse(disabled.contains(CAPACITY_CONFIG), "扩容关闭时不得入队 RSB capacity 配置")

        // 冲突状态：capacity lane 整体不入队。
        resetInventoryExpansionForTesting()
        InventoryStackLimitHook.configureExpansionEnabled(true)
        val conflicted = mutableListOf<String>()
        connector.connectLate(listOf("StackUp"), { true }) { conflicted += it }
        assertFalse(conflicted.contains(CAPACITY_CONFIG), "检测到冲突 mod 时不得入队 RSB capacity 配置")

        // 黑名单：只跳过对应 mod 的 capacity 配置。
        val blacklisted = mutableListOf<String>()
        connector.connectLate(emptyList(), { true }, setOf(MOD_ID)) { blacklisted += it }
        assertFalse(blacklisted.contains(CAPACITY_CONFIG), "modid 被黑名单命中时不得入队 RSB capacity 配置")
    }

    @Test
    fun compiledMixinClass_shouldCarryMixinAnnotationsAndTargetSelector() {
        // 结构检查：编译产物必须真实携带注解与目标串，防止源文件与字节码脱节。
        val mixinClass = Class.forName("$PACKAGE.$MIXIN_CLASS")
        val classBytes = requireNotNull(mixinClass.getResourceAsStream("$MIXIN_CLASS.class")) {
            "无法读取 $MIXIN_CLASS.class"
        }.use { it.readBytes() }

        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Mixin;"), "编译产物应携带 @Mixin")
        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Pseudo;"), "编译产物应携带 @Pseudo")
        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Shadow;"), "编译产物应携带 @Shadow")
        assertTrue(
            classBytes.containsAscii("Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;"),
            "编译产物应携带 @ModifyReturnValue 注入器",
        )
        assertTrue(
            classBytes.containsAscii("getStackLimit(ILnet/minecraft/item/ItemStack;)I"),
            "编译产物应携带完整目标 descriptor",
        )
        assertTrue(
            classBytes.containsAscii("com.cleanroommc.retrosophisticatedbackpacks.inventory.BackpackItemStackHandler"),
            "编译产物应携带 RSB 目标类名",
        )
        assertTrue(classBytes.containsAscii("stacks"), "编译产物应携带 shadow 字段名")
        assertFalse(classBytes.containsAscii("kotlin/jvm/internal"), "handler 必须是纯 Java，不依赖 Kotlin 运行期")
    }

    private fun readSource(): String = String(
        Files.readAllBytes(Paths.get("src/main/java", PACKAGE.replace('.', '/'), "$MIXIN_CLASS.java")),
        Charsets.UTF_8,
    )

    /**
     * 只保留代码：类注释为了记录证据会引用 `insertItem`/`getSlotLimit`/`BackpackWrapper` 等词，
     * 直接对全文断言会把「注释里提到」误当成「代码里做了」，形成假绿或假红。
     */
    private fun String.codeOnly(): String = replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    private fun jsonString(json: String, key: String): String? = Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)

    /** 读未加引号的 JSON 标量（如 `"required": false`）；字符串值请用 [jsonString]。 */
    private fun jsonScalar(json: String, key: String): String? = Regex("\"$key\"\\s*:\\s*([A-Za-z0-9_.-]+)").find(json)?.groupValues?.get(1)

    private fun jsonStringArray(json: String, key: String): List<String> = Regex("\"$key\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL)
        .find(json)
        ?.groupValues
        ?.get(1)
        ?.let { body -> Regex("\"([^\"]+)\"").findAll(body).map { it.groupValues[1] }.toList() }
        .orEmpty()

    private fun ByteArray.containsAscii(value: String): Boolean {
        if (isEmpty()) {
            return false
        }

        val target = value.encodeToByteArray()
        val lastIndex = size - target.size
        if (lastIndex < 0) {
            return false
        }

        for (index in 0..lastIndex) {
            var matches = true
            for (offset in target.indices) {
                if (this[index + offset] != target[offset]) {
                    matches = false
                    break
                }
            }
            if (matches) {
                return true
            }
        }
        return false
    }

    private companion object {
        const val CAPACITY_CONFIG = "mixins.stackupup.capacity.late.retrosophisticatedbackpacks.json"
        const val PACKAGE = "io.alexjoest.stackupup.mixin.late.retrosophisticatedbackpacks"
        const val MIXIN_CLASS = "RetroSophisticatedBackpacksStackLimitMixin"
        const val MOD_ID = "retro_sophisticated_backpacks"
    }
}
