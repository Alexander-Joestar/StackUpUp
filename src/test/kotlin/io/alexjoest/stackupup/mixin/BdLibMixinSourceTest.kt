package io.alexjoest.stackupup.mixin

import io.alexjoest.stackupup.StackLimitHooks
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
 * bdlib 容量 Mixin 的结构检查（**不是** 行为验证，也不是 Mixin launch test）。
 *
 * 本类只能证明三件事：源文件与打包配置声明的注入形状、编译产物常量池里真的带这些注解/名字、
 * connector 的登记与 mod 在场 gating 判定。它**证明不了**运行时真的命中了目标方法——名字匹配发生在
 * 类加载期，JVM 单元测试碰不到。
 *
 * 背景（源码事实 bdlib 1.14.4 + 发布 jar `bdlib-1.14.4.1-mc1.12.2.jar` 的 `javap`）：`BaseInventory` 是 Scala trait，
 * 64 只在伴生静态 helper `BaseInventory$class.getInventoryStackLimit(BaseInventory)I` 的方法体里；
 * 4 个转发体只生成同签名转发（`invokestatic BaseInventory$class.getInventoryStackLimit`），
 * 方法体内没有 `BIPUSH 64`，因此 `InventoryStackLimitTransformer` 按源码可确定不改写它们。
 * 第 4 个 `TileBaseProcessor` 是抽象类经 trait 混入而成为实现者的形态，容易被「直接 extends 该 trait」的直觉漏掉。
 */
class BdLibMixinSourceTest {
    @BeforeEach
    fun enableCapacityProfiles() {
        resetInventoryExpansionForTesting()
        InventoryStackLimitHook.configureExpansionEnabled(true)
    }

    @AfterEach
    fun resetCapacityProfiles() {
        resetInventoryExpansionForTesting()
    }

    @Test
    fun bdLibInventoryStackLimitMixin_shouldTargetAllFourScalaTraitForwarders() {
        val mixin = read(MIXIN_SOURCE)

        // 枚举护栏：这条集合不是从源码结构推断的，而是对发布 jar
        // `bdlib-1.14.4.1-mc1.12.2.jar` 全量 grep `BaseInventory$class` 后穷举得到的——命中 5 个 class，
        // 其中 1 个是 helper 自身 `BaseInventory$class`，剩下 4 个就是下面这 4 个转发体。
        // 断言写成「targets 恰好等于该 4 元素集合」是**收紧**：任何遗漏或误加都会立刻变红。
        // 局限（如实记录）：这只是一条 pinned 常量比对，它不能自动发现未来版本的 bdlib 新增转发体；
        // 那条只能靠重新对该 jar 跑 grep/javap 来发现，本测试不假装能覆盖。
        assertEquals(
            EXPECTED_FORWARDERS.toSet(),
            mixinTargets(mixin).toSet(),
            "targets 必须恰好是 jar 内引用 BaseInventory\$class.getInventoryStackLimit 的 4 个转发体；" +
                "不得遗漏、也不得把第三方（gendustry/ae2stuff）自己生成的转发体纳进来",
        )
        assertEquals(
            EXPECTED_FORWARDERS,
            mixinTargets(mixin),
            "注释里记录的转发体顺序应与注解一致，便于逐条对照 jar 证据",
        )
        assertTrue(mixin.contains("@Pseudo"), "未装 bdlib 时目标类不在编译类路径，必须 Pseudo 跳过")
        assertTrue(mixin.contains("remap = false"), "mod 类成员按 class 文件真实名匹配，不做映射重写")
        assertTrue(mixin.contains("@ModifyReturnValue"), "只改 getter 返回值，用 @ModifyReturnValue")
        assertTrue(mixin.contains("require = 0"), "目标缺失/改名时必须静默跳过，不中断类加载")
        // 否定断言只看代码：javadoc 里为了记录写入面证据会引用 setInventorySlotContents/insertItem。
        val code = mixin.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        assertFalse(code.contains("@Redirect"), "不得新增 @Redirect")
        assertFalse(code.contains("@Overwrite"), "不得使用 @Overwrite")
        assertFalse(code.contains("@ModifyConstant"), "转发体里没有字面量可改，@ModifyConstant 在这里必然是死注入")
        assertFalse(code.contains("insertItem"), "setter/写入路径保持原语义，不注入写入面")
        assertFalse(code.contains("setInventorySlotContents"), "setter 不截断的原语义不得改动")
    }

    @Test
    fun bdLibTraitForwarders_shouldStayPinnedToTheJarEnumeratedSet() {
        // 「trait 实现者」不等于「直接 extends 该 trait 的类」：TileBaseProcessor 是 abstract class，
        // 经 `with PersistentInventoryTile with SidedInventory` 由 scalac 合并默认实现，也生成了自己的
        // func_70297_j_() 转发体。历史上把集合锁成 3 个正是漏掉这一形态。这条用例把「抽象类经 trait 混入」
        // 这一形态单独钉住，防止有人按“trait 直接实现者”重新缩回去。
        assertTrue(
            EXPECTED_FORWARDERS.contains("net.bdew.lib.power.TileBaseProcessor"),
            "TileBaseProcessor 必须留在 target 集合内：javap 实证它是第 4 个转发体",
        )
        val mixin = read(MIXIN_SOURCE)
        // 这里是**原始源文件**（含 javadoc）：错误声明正是写在注释里的，所以不能先剥注释。
        assertFalse(
            mixin.contains("仅有的三个") || mixin.contains("共 3 个") || mixin.contains("三个 target"),
            "javadoc 不得再声称只有三个实现者",
        )
        // bdlib 自身的 trait 不是可注入目标：它们没有自己的转发体。
        listOf(
            "net.bdew.lib.tile.inventory.BaseInventory",
            "net.bdew.lib.tile.inventory.InventoryTile",
            "net.bdew.lib.tile.inventory.SidedInventory",
            "net.bdew.lib.tile.inventory.PersistentInventoryTile",
        ).forEach { trait ->
            assertFalse(
                mixinTargets(mixin).contains(trait),
                "$trait 是 trait 而非转发体，不得登记为 target",
            )
        }
    }

    @Test
    fun bdLibInventoryStackLimitMixin_shouldDeclareSrgAndMcpGetterNames() {
        // 只保留代码：类注释为了记录证据会引用方法名与重载，不能让它们参与断言。
        val mixin = read(MIXIN_SOURCE).replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

        // getInventoryStackLimit 是 IInventory 成员：生产 jar 真名 func_70297_j_()I，dev 环境是
        // getInventoryStackLimit()I。remap = false 不查 refmap，两个名字必须成对声明在同一个 method 选择器里。
        assertTrue(mixin.contains("func_70297_j_()I"), "必须声明 SRG 名：生产环境真名")
        assertTrue(mixin.contains("getInventoryStackLimit()I"), "必须保留 MCP 名：dev 环境真名")
        // receiver-aware 重载内部即包含 shouldBypassInventoryStackLimit(receiver) + prepared 判定，
        // 与 actuallyadditions/IE/refinedstorage 同形；再手写一次 bypass 检查是重复判定，多一次分支。
        assertTrue(
            mixin.contains("StackLimitHooks.getInventoryCompatibilityStackSize(this, original)"),
            "必须走 receiver-aware 的容量 gate（黑名单 + 扩容开关 + prepared 状态）",
        )
        assertFalse(
            mixin.contains("StackLimitHooks.getInventoryCompatibilityStackSize(original)"),
            "不得使用无 receiver 的重载：那样黑名单判定会与 receiver 脱钩",
        )
        assertFalse(mixin.contains("getCompatibilityStackSize()"), "不得绕过容量 gate 直接取配置上限")
    }

    @Test
    fun bdLibInventoryStackLimitMixin_shouldCompileWithMixinAnnotationsInBytecode() {
        // 字节码结构检查：注解值与目标名字以 UTF8 存于常量池（containsAscii 可证），
        // 防止源文件与编译产物脱节（源文件写了但没编进去 / 被 Spotless 之外的工具改写）。
        val mixinClass = Class.forName("io.alexjoest.stackupup.mixin.late.bdlib.BdLibInventoryStackLimitMixin")
        val classBytes = requireNotNull(mixinClass.getResourceAsStream("BdLibInventoryStackLimitMixin.class")) {
            "无法读取 BdLibInventoryStackLimitMixin.class"
        }.use { it.readBytes() }

        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Mixin;"), "编译产物应携带 @Mixin 注解")
        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Pseudo;"), "编译产物应携带 @Pseudo 注解")
        assertTrue(
            classBytes.containsAscii("Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;"),
            "编译产物应携带 @ModifyReturnValue 注入器",
        )
        listOf(
            "net.bdew.lib.tile.inventory.SimpleInventory",
            "net.bdew.lib.data.DataSlotInventory",
            "net.bdew.lib.items.inventory.InventoryItemAdapter",
            "net.bdew.lib.power.TileBaseProcessor",
        ).forEach { target ->
            assertTrue(classBytes.containsAscii(target), "编译产物应携带 target $target")
        }
        assertTrue(classBytes.containsAscii("func_70297_j_()I"), "编译产物应携带 SRG 方法名")
        assertTrue(classBytes.containsAscii("getInventoryStackLimit()I"), "编译产物应携带 MCP 方法名")
        assertTrue(classBytes.containsAscii("io/alexjoest/stackupup/StackLimitHooks"), "编译产物应引用 StackLimitHooks")
        assertFalse(classBytes.containsAscii("kotlin/"), "src/main/java 的 Mixin handler 必须保持纯 Java，不依赖 Kotlin 运行时")
    }

    @Test
    fun bdLibCapacityConfig_shouldBeRegisteredUnderBdLibModIdAndGated() {
        val config = read("src/main/resources/$CAPACITY_CONFIG")

        assertTrue(config.contains("\"package\": \"io.alexjoest.stackupup.mixin.late.bdlib\""), "配置 package 必须指向 bdlib mixin 包")
        assertTrue(config.contains("\"BdLibInventoryStackLimitMixin\""), "配置必须登记 mixin 类")
        assertTrue(config.contains("\"required\": false"), "bdlib 未装时不得让整个构建失败")
        assertTrue(config.contains("\"refmap\": \"\${refmap}\""), "refmap 必须走构建期占位符替换")

        val connector = StackUpUpMixinConnector()
        assertTrue(
            connector.capacityModules.any { it.config == CAPACITY_CONFIG && it.modId == "bdlib" },
            "capacity 配置必须以 modid=bdlib 登记在 connector capacity 模块表",
        )
        assertTrue(
            connector.shouldQueue(CAPACITY_CONFIG, { it == "bdlib" }, connector.capacityModules),
            "modid=bdlib 存在时配置应入队",
        )
        assertFalse(
            connector.shouldQueue(CAPACITY_CONFIG, { false }, connector.capacityModules),
            "modid 缺失时配置应跳过",
        )
        assertFalse(
            connector.capacityModules.any { it.modId == "bdlib" && it.config.startsWith("mixins.stackupup.late.") },
            "bdlib 只有可选容量扩展，不需要 ordinary late 配置",
        )
    }

    @Test
    fun bdLibCapacityHook_shouldExpandOnlyOnVanillaLimitAndRespectBypass() {
        // 行为验证（调用真实 hook，非 Mixin 装载）：扩展只在原值为 64 时生效，
        // 黑名单 receiver 原样返回。这里用的是与 Mixin handler 相同的两次调用，不依赖 Mixin 是否命中。
        val previousMax = io.alexjoest.stackupup.StackUpUpConfig.maxStackSize
        try {
            io.alexjoest.stackupup.StackUpUpConfig.maxStackSize = 256
            InventoryStackLimitHook.configureExpansionEnabled(true)
            StackLimitHooks.installInventoryStackLimitBlacklistForTesting(arrayOf())

            assertEquals(256, StackLimitHooks.getInventoryCompatibilityStackSize(ForwardingInventory(), 64))
            assertEquals(8, StackLimitHooks.getInventoryCompatibilityStackSize(ForwardingInventory(), 8))

            val packageName = ForwardingInventory::class.java.name.substringBeforeLast('.')
            StackLimitHooks.installInventoryStackLimitBlacklistForTesting(arrayOf(packageName))
            assertTrue(StackLimitHooks.shouldBypassInventoryStackLimit(ForwardingInventory()))
            assertEquals(64, StackLimitHooks.getInventoryCompatibilityStackSize(ForwardingInventory(), 64))
        } finally {
            io.alexjoest.stackupup.StackUpUpConfig.maxStackSize = previousMax
            resetInventoryExpansionForTesting()
        }
    }

    /** 仅用于把 bdlib 的包前缀喂给黑名单判定；不实现 IInventory（测试不加载 MC 库存类）。 */
    private class ForwardingInventory

    private fun read(path: String): String = String(Files.readAllBytes(Paths.get(path)), Charsets.UTF_8)

    private fun mixinTargets(source: String): List<String> {
        val start = source.indexOf("@Mixin(")
        assertTrue(start >= 0, "@Mixin 必须存在")
        val end = source.indexOf(')', start)
        assertTrue(end > start, "@Mixin(...) 参数必须闭合")
        return Regex("\"([^\"]+)\"")
            .findAll(source.substring(start, end))
            .map { it.groupValues[1] }
            .toList()
    }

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
        const val CAPACITY_CONFIG = "mixins.stackupup.capacity.late.bdlib.json"
        const val MIXIN_SOURCE =
            "src/main/java/io/alexjoest/stackupup/mixin/late/bdlib/BdLibInventoryStackLimitMixin.java"

        /**
         * 对发布 jar `bdlib-1.14.4.1-mc1.12.2.jar` 全量 `grep -l 'BaseInventory\$class'` 的穷举结果，
         * 剔除 helper 自身 `net/bdew/lib/tile/inventory/BaseInventory$class.class` 后的 4 个转发体。
         * 逐类 `javap -p -c` 均实证为 `func_70297_j_()` → `invokestatic BaseInventory$class.getInventoryStackLimit`。
         */
        val EXPECTED_FORWARDERS = listOf(
            "net.bdew.lib.tile.inventory.SimpleInventory",
            "net.bdew.lib.data.DataSlotInventory",
            "net.bdew.lib.items.inventory.InventoryItemAdapter",
            "net.bdew.lib.power.TileBaseProcessor",
        )
    }
}
