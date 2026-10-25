package io.alexjoest.stackupup.mixin

import io.alexjoest.stackupup.bootstrap.StackUpUpMixinConnector
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 结构检查（非行为验证）：核对 libnine 专用 capacity late mixin 的源文本、配置登记与编译产物。
 * 真实注入命中与写入行为需实机验证，本类不作任何运行时声明。
 */
class LibNineMixinSourceTest {

    private fun read(relativePath: String) = String(
        Files.readAllBytes(Paths.get(relativePath)),
        Charsets.UTF_8,
    )

    @Test
    fun aspectSlotMixin_shouldTargetNoArgGetterWithPseudoAndCompatibilityHook() {
        val mixin = read(MIXIN_SOURCE)
        val code = mixin.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")

        // 64 在无参 getSlotLimit()I；getSlotLimit(I)I 只是转发体，不含字面量，因此不能按 (I)I 注入。
        assertTrue(
            code.contains("method = \"getSlotLimit()I\""),
            "必须注入无参 getSlotLimit()I：libnine 的 64 与三条消费者都在该重载上",
        )
        assertFalse(
            code.contains("getSlotLimit(I)I"),
            "无参重载是唯一事实源；(I)I 只是转发体，不得作为注入目标",
        )
        assertTrue(code.contains("@ModifyReturnValue"), "改返回值的注入应使用 @ModifyReturnValue")
        assertTrue(
            code.contains("StackLimitHooks.getInventoryCompatibilityStackSize(this, original)"),
            "handler 必须走 receiver-aware 兼容 hook，以便黑名单与扩容开关在同一判定面生效",
        )
        assertTrue(code.contains("@Pseudo"), "libnine 未加载时目标类不在编译类路径，必须 Pseudo 跳过")
        assertTrue(
            code.contains("targets = \"io.github.phantamanta44.libnine.capability.impl.L9AspectSlot\""),
            "目标类必须是 libnine 的 L9AspectSlot",
        )
        assertTrue(code.contains("remap = false"), "第三方 mod 自有成员不做映射重写")
        assertTrue(code.contains("require = 0"), "目标缺失时必须静默跳过")
        assertFalse(code.contains("@Redirect"), "不得新增 @Redirect")
        assertFalse(code.contains("@Overwrite"), "不得使用 @Overwrite")
        assertFalse(code.contains("import kotlin."), "Mixin handler 必须保持纯 Java")

        // libnine ByteUtils 用有符号 byte 写数量（writeByte((byte)count) / byte amount = readByte()），
        // 127 是无损往返上界；超过它会把数量写成负数或按低 8 位截断，属数据损坏。
        assertTrue(
            code.contains("@Unique"),
            "mixin 内的常量必须用 @Unique 声明，避免合并进目标类时命名冲突",
        )
        assertTrue(
            code.contains("BYTE_SAFE_LIMIT = 127"),
            "必须有 127 上限常量：libnine ByteUtils 的有符号 byte 计数上界",
        )
        assertTrue(
            code.contains("Math.min(StackLimitHooks.getInventoryCompatibilityStackSize(this, original), BYTE_SAFE_LIMIT)"),
            "handler 结果必须与 127 取小；否则扩展上限会超出 libnine 可无损序列化的范围",
        )
    }

    @Test
    fun aspectSlotMixin_shouldHaveStructuralEvidenceInCompiledBytecode() {
        val mixinClass = Class.forName("io.alexjoest.stackupup.mixin.late.libnine.L9AspectSlotLimitMixin")
        val classBytes = requireNotNull(mixinClass.getResourceAsStream("L9AspectSlotLimitMixin.class")) {
            "无法读取 L9AspectSlotLimitMixin.class"
        }.use { it.readBytes() }

        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Mixin;"), "编译产物应携带 @Mixin 注解")
        assertTrue(classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Pseudo;"), "编译产物应携带 @Pseudo 注解")
        assertTrue(
            classBytes.containsAscii("Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;"),
            "编译产物应携带 @ModifyReturnValue 注入器",
        )
        assertTrue(classBytes.containsAscii("getSlotLimit()I"), "编译产物应携带无参 getSlotLimit 目标")
        assertTrue(
            classBytes.containsAscii("io/alexjoest/stackupup/StackLimitHooks"),
            "编译产物应引用 StackLimitHooks",
        )
        assertTrue(classBytes.containsAscii("BYTE_SAFE_LIMIT"), "编译产物应携带 127 上限常量的字段名")
        assertTrue(
            classBytes.containsAscii("Lorg/spongepowered/asm/mixin/Unique;"),
            "编译产物应携带 @Unique 注解：常量不得与目标类成员冲突",
        )
    }

    @Test
    fun aspectSlotMixin_shouldBeRegisteredAsLibNineCapacityProfileOnly() {
        val connector = StackUpUpMixinConnector()

        assertTrue(
            connector.capacityModules.any { it.config == CAPACITY_CONFIG && it.modId == "libnine" },
            "libnine capacity 配置必须以 modid=libnine 登记在 connector capacity 模块表",
        )
        assertTrue(
            connector.shouldQueue(CAPACITY_CONFIG, { it == "libnine" }, connector.capacityModules),
            "modid=libnine 存在时配置应入队",
        )
        assertFalse(
            connector.shouldQueue(CAPACITY_CONFIG, { false }, connector.capacityModules),
            "modid 缺失时配置应跳过",
        )
        assertFalse(
            connector.shouldQueue(CAPACITY_CONFIG, { true }),
            "libnine mixin 只能由 capacity 配置登记，不得进入 ordinary late 模块表",
        )
        assertEquals(
            1,
            connector.capacityModules.count { it.config == CAPACITY_CONFIG },
            "capacity 模块表只允许登记一次（重复会触发 connector 唯一性检查失败）",
        )
        assertFalse(
            Files.exists(Paths.get("src", "main", "resources", "mixins.stackupup.late.libnine.json")),
            "libnine 没有 ordinary late 配置：其唯一改动点是可选容量扩展",
        )
    }

    @Test
    fun capacityConfig_shouldDeclareExactlyOnePseudoMixin() {
        val config = read("src/main/resources/$CAPACITY_CONFIG")

        assertTrue(config.contains("\"required\": false"), "缺失 libnine 时配置不得强制加载")
        assertTrue(
            config.contains("\"package\": \"io.alexjoest.stackupup.mixin.late.libnine\""),
            "配置 package 必须指向 libnine mixin 目录",
        )
        assertTrue(config.contains("\"L9AspectSlotLimitMixin\""), "配置应登记 L9AspectSlotLimitMixin")
        assertEquals(
            1,
            Regex("\"(L9AspectSlotLimitMixin)\"").findAll(config).count(),
            "配置中每个 mixin 只应出现一次",
        )
    }

    private companion object {
        const val CAPACITY_CONFIG = "mixins.stackupup.capacity.late.libnine.json"
        const val MIXIN_SOURCE =
            "src/main/java/io/alexjoest/stackupup/mixin/late/libnine/L9AspectSlotLimitMixin.java"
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
}
