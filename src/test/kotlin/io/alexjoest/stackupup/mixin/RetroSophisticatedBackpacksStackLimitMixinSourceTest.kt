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
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Retro Sophisticated Backpacks 背包容量 mixin 的配置登记、connector 排队与编译产物结构检查
 * （**结构检查，非行为验证**，唯一例外是两个 `mixinCapacity_*` connector 行为用例）。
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
 * **为什么出箱是 0 条规则（不是「目录里没有规则文件」）**：磁盘上有两个规则文件：空的 `main.su`
 * （`RuleFileTemplate.kt:12` 写空串）和非空 `example.su`（`postInit` 经
 * `RuleRuntimeCoordinator.syncExampleFiles` → `RuleFileExampleTemplate.refreshExample` 写入）；
 * 后者被 `RuleSourceLocator.kt:79` 按文件名排除，`example.su.md` 在 `:89` 同样排除，
 * 故加载集只剩空的 `main.su`。该前提由
 * `RuleSourceLocatorTest.emptyLoadSetWhenOnlyEmptyMainAndNonEmptyExamplesExist` 守护。
 *
 * **C2501（生产 obf 实证失效）**：旧实现 `@Shadow protected NonNullList<ItemStack> stacks` 在运行期抛
 * `@Shadow field stacks was not located in the target class`（e2ee latest.log:10844-10845）。根因不是描述符
 * 形态，而是 Mixin 的 `@Shadow` **字段**解析只扫描目标类**自身声明**的字段
 * （`TargetClassContext.findAliasedField`，生产版本 0.8.7；0.8.5 范围相同），而 `stacks` 声明在父类
 * `ItemStackHandler`。故改为经 Forge 公开接口 `IItemHandler#getStackInSlot(int)` 读槽内栈
 * （父类实现即 `stacks.get(index)`，同一元素），取商语义不变。判别取证见
 * `docs/agent/c2501-obf-shadow-audit.md`。
 *
 * **这些断言只能验证「登记与声明形状」，验证不了运行时是否真的命中。** 目标类来自 `local-dev-mods/`
 * （`.gitignore` 排除，不进版本库），CI/干净检出上没有 RSB jar 可供探测，因此「注入是否命中」
 * 「容量是否守恒」在结构测试里一律是 UNKNOWN；真实验证需实机放入 >64 物品观察背包容量。
 * 容量 gate 形态由 `CapacityGetterGateAuditTest` 统一核验，本类只补一条该审计覆盖不到的不变量，
 * 见 `compiledMixinClass_shouldKeepTheInlineGateAndNotDelegateToTheCompatibilityHelper`。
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
        assertFalse(
            classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Shadow;"),
            "编译产物不得携带 @Shadow：父类 stacks 字段不可 shadow，已改走 IItemHandler 公开 API",
        )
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
        assertTrue(
            classBytes.containsAscii("net/minecraftforge/items/IItemHandler"),
            "编译产物应经 Forge 公开接口 IItemHandler 读槽内栈",
        )
        assertFalse(
            classBytes.containsAscii("net/minecraft/util/NonNullList"),
            "编译产物不得携带 NonNullList 类型描述符",
        )
        assertFalse(
            classBytes.containsAscii("BackpackWrapper"),
            "编译产物不得引用 BackpackWrapper 类型：RSB 无 Maven 坐标，引用会让无本地 jar 的检出编译失败",
        )
        assertFalse(classBytes.containsAscii("kotlin/jvm/internal"), "handler 必须是纯 Java，不依赖 Kotlin 运行期")
    }

    /**
     * 结构检查（读编译产物的**真实指令**，不是源文本）：空槽容量必须保留「传入栈上限 × 升级倍率」的乘法结构，
     * 不能把返回值整体替换成兼容上限，否则倍率被丢掉（CDR §3.15、本 mixin 类注释 `:140-142`）。
     *
     * 为什么这条按文件隔离在本类、而不是放进 `CapacityGetterGateAuditTest`：后者的负向断言检的是
     * `StackLimitHooks.getCompatibilityStackSize()`（无参，`StackLimitHooks.kt:43`），与这里禁止的
     * `getInventoryCompatibilityStackSize`（`:118`/`:124`/`:130` 三个重载）是不同成员。而
     * `getInventoryCompatibilityStackSize` 是 Ae2、BdLib 等容量 mixin 的**合法**用法
     * （`Ae2MixinSourceTest:102-108`、`BdLibMixinSourceTest:117-121` 正向断言它），把它写成全局负向断言会让
     * 那些用例变红，因此只能按文件声明期望。
     *
     * 为什么用字节码而不是源文本 `contains`：约束的对象是「返回路径没有被 helper 整体替换」，
     * ASM 读出的 `invokestatic` 目标就是 Mixin 运行期真正执行的东西；源文本匹配会被注释、字符串字面量或
     * 换行排版影响（`CapacityGetterGateAuditTest` 的注释剥离回归就是这么来的）。
     */
    @Test
    fun compiledMixinClass_shouldKeepTheInlineGateAndNotDelegateToTheCompatibilityHelper() {
        val mixinClass = Class.forName("$PACKAGE.$MIXIN_CLASS")
        val classBytes = requireNotNull(mixinClass.getResourceAsStream("$MIXIN_CLASS.class")) {
            "无法读取 $MIXIN_CLASS.class"
        }.use { it.readBytes() }
        val calls = staticCallTargets(classBytes)

        assertFalse(
            calls.any { it.startsWith("io/alexjoest/stackupup/StackLimitHooks.getInventoryCompatibilityStackSize(") },
            "不得调用 getInventoryCompatibilityStackSize：它把返回值整体替换成兼容上限，丢掉 RSB 的升级倍率。" +
                "实际 invokestatic: $calls",
        )
        listOf(
            "io/alexjoest/stackupup/core/InventoryStackLimitHook.isExpansionEnabled()Z",
            "io/alexjoest/stackupup/core/InventoryStackLimitHook.isPrepared()Z",
            "io/alexjoest/stackupup/StackLimitHooks.shouldBypassInventoryStackLimit(Ljava/lang/Object;)Z",
        ).forEach { gateCall ->
            assertTrue(
                gateCall in calls,
                "fail-closed 容量门的三条静态调用必须真实存在于字节码（扩容关闭 / 未就绪 / 黑名单命中时保持原值）；" +
                    "缺少 $gateCall，实际 invokestatic: $calls",
            )
        }
    }

    /** 读 class 文件里全部 `invokestatic` 目标，返回 `owner.name descriptor` 形式的集合。 */
    private fun staticCallTargets(classBytes: ByteArray): Set<String> {
        val targets = mutableSetOf<String>()
        ClassReader(classBytes).accept(
            object : ClassVisitor(Opcodes.ASM5) {
                override fun visitMethod(access: Int, name: String?, descriptor: String?, signature: String?, exceptions: Array<out String>?): MethodVisitor? =
                    object : MethodVisitor(Opcodes.ASM5) {
                        override fun visitMethodInsn(opcode: Int, owner: String?, name: String?, descriptor: String?, isInterface: Boolean) {
                            if (opcode == Opcodes.INVOKESTATIC) {
                                targets += "$owner.$name$descriptor"
                            }
                        }
                    }
            },
            ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES,
        )
        return targets
    }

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
