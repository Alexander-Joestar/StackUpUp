package io.alexjoest.stackupup.mixin

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * SlotItemHandlerMixin 编译产物的名称结构检查（**结构检查，非行为验证**）。
 *
 * 背景（C2501，e2ee latest.log:4864-4865 实证）：旧实现 `@Shadow public abstract int getSlotStackLimit();`
 * 在生产运行期抛 `InvalidMixinException ... @Shadow method getSlotStackLimit()I ... was not located in the
 * target class net.minecraftforge.items.SlotItemHandler`，整个 mixin 注入全部失效。原因不是 Forge 版本，而是
 * 名称空间：`remap = false` 让 Mixin 按注解字面名匹配且不查 refmap，而 `getSlotStackLimit` 是 dev（MCP）真名，
 * 生产运行时是 SRG 名 `func_75219_a`（`javap -p -s -c` 确认目标类自身声明 `public int a()`，descriptor `()I`，
 * 方法体即 `itemHandler.getSlotLimit(index)`）。判别与取证见 `docs/agent/c2501-obf-shadow-audit.md`。
 *
 * 修正为两条可静态核对的形状：①不再 `@Shadow` 槽位上限，改经父类静态类型 `Slot` 调用
 * `getSlotStackLimit()`（reobf 会把它重命名为 `Slot.func_75219_a`，虚分派仍落在目标类覆写上）；
 * ②注入选择器同时声明 MCP 名 `getItemStackLimit` 与 SRG 名 `func_178170_b`，`require = 1` 保证至少一个命中。
 *
 * **局限：本类证明不了运行时真的命中。** 它只读编译产物的常量池；名字匹配发生在类加载期，
 * JVM 单元测试碰不到。真实验证只有 `runObfClient` 实跑或对发布 jar 做 `javap`。
 */
class SlotItemHandlerMixinSourceTest {

    @Test
    fun compiledMixinClass_shouldCarryBothNamesAndVanillaSlotCallSite() {
        val className = "io.alexjoest.stackupup.mixin.early.SlotItemHandlerMixin"
        val classBytes = requireNotNull(Class.forName(className).getResourceAsStream("SlotItemHandlerMixin.class")) {
            "无法读取 SlotItemHandlerMixin.class"
        }.use { it.readBytes() }

        assertTrue(classBytes.containsAscii("org/spongepowered/asm/mixin/Mixin;"), "应携带 @Mixin")
        assertFalse(
            classBytes.containsAscii("org/spongepowered/asm/mixin/Shadow;"),
            "编译产物不得携带 @Shadow：MCP 名在生产 SRG 环境不存在，会让整个 mixin 加载失败",
        )
        assertTrue(classBytes.containsAscii("getItemStackLimit"), "编译产物应携带 MCP 选择器名")
        assertTrue(classBytes.containsAscii("func_178170_b"), "编译产物应携带 SRG 选择器名")
        // 方法体里的引用在 dev 产物上仍是 MCP 名（常量池里 Slot 与 getSlotStackLimit 是两个独立 Utf8 项，
        // 字节码指令为 invokevirtual Slot.getSlotStackLimit），由 reobfJar 重命名为 Slot.func_75219_a。
        // 经父类静态类型调用才可被 reobf 改名；以 Forge 类名为 owner 的调用不在映射表内。
        assertTrue(classBytes.containsAscii("net/minecraft/inventory/Slot"), "编译产物应引用 Slot 作为接收者类型")
        assertTrue(classBytes.containsAscii("getSlotStackLimit"), "编译产物应调用 Slot#getSlotStackLimit")
        assertTrue(
            classBytes.containsAscii("Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;"),
            "编译产物应携带 @ModifyReturnValue 注入器",
        )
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
