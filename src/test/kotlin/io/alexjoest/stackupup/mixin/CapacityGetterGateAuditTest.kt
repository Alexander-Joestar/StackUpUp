package io.alexjoest.stackupup.mixin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class CapacityGetterGateAuditTest {
    @Test
    fun allCapacityGetterMixinsUseFailClosedInventoryGate() {
        val paths = listOf(
            "early/CommandGiveMixin.java",
            "early/CommandReplaceItemMixin.java",
            "early/ForgeItemHandlerLimitMixin.java",
            "early/ServerRecipeBookHelperMixin.java",
            "early/VanillaInventoryLimitMixin.java",
            "early/VanillaCraftingInventoryLimitMixin.java",
            "late/actuallyadditions/TileEntityInventoryBaseMixin.java",
            "late/ae2/AppEngInternalAEInventoryMixin.java",
            "late/ae2/AppEngInternalInventoryMixin.java",
            "late/ae2supergiant/AppEngInternalInventoryMixin.java",
            "late/ae2supergiant/ContainerAdapterMixin.java",
            "late/bdlib/BdLibInventoryStackLimitMixin.java",
            "late/brandonscore/BrandonsCoreInventoryLimitMixin.java",
            "late/colossalchests/ColossalChestsTileMixin.java",
            "late/cyclopscore/SimpleInventoryMixin.java",
            "late/enderio/EnderIOInventorySlotLimitMixin.java",
            "late/enderio/EnderIOMachineInventoryLimitMixin.java",
            "late/enderio/EnderIOSlottedInventoryLimitMixin.java",
            "late/ic2/InvSlotMixin.java",
            "late/immersiveengineering/IEInventoryHandlerMixin.java",
            "late/immersiveengineering/IEMachineSlotLimitMixin.java",
            "late/integrateddynamics/TileMechanicalMachineMixin.java",
            "late/libnine/L9AspectSlotLimitMixin.java",
            "late/limelib/CommonTileInventoryMixin.java",
            "late/mantle/TileInventoryMixin.java",
            "late/nuclearcraft/NuclearCraftTileInventoryLimitMixin.java",
            "late/refinedstorage/NetworkNodeStorageMonitorMixin.java",
            "late/retrosophisticatedbackpacks/RetroSophisticatedBackpacksStackLimitMixin.java",
            "late/sophisticatedcore/SophisticatedCoreInventoryHandlerMixin.java",
            "late/techreborn/RebornCoreInventoryMixin.java",
        )

        paths.forEach { relativePath ->
            val source = mixinSource(relativePath)
            assertTrue(
                source.usesCapacityGate(),
                "$relativePath must use the fail-closed capacity gate",
            )
            assertFalse(
                source.contains("StackLimitHooks.getCompatibilityStackSize()"),
                "$relativePath must not bypass the capacity gate",
            )
        }
        assertEquals(
            capacityGateMixinSources(),
            paths.toSet(),
            "清单必须与 src/main/java 下实际调用容量 gate 的 mixin 源逐一对应：新增或删除容量 getter mixin 时同步本清单",
        )
    }

    /**
     * EnderIO 机器容量 mixin 只保留 `AbstractInventoryMachineEntity`，而且它**不是** transformer 的重复路径：
     * `javap -p` 在 `EnderIO-CEu-5.5.1` 上显示该类是 `public abstract class ... extends
     * AbstractMachineEntity`，整条祖先链（`AbstractMachineEntity` → `TileEntityEio` →
     * `com.enderio.core.common.TileEntityBase` → `TileEntity`）**没有任何一环 implements `IInventory`**；
     * 真正桥接 `IInventory` 的是内部类 `AbstractInventoryMachineEntity$InventoryWrapper`，它的
     * `func_70297_j_()` 转调 `this$0.getInventoryStackLimit()`。因此 `isStackLimitTarget` 不会命中
     * `AbstractInventoryMachineEntity`，transformer 不改写它的 `bipush 64`，这个 mixin 是唯一的容量来源。
     * `TileEnchanter`（`implements ISidedInventory`，getter 是 `func_70297_j_()` + `bipush 64`）满足结构化
     * 目标判定，transformer 已在类加载时改写它，所以不再作为 mixin target（否则同一字面量被替换两次）。
     */
    @Test
    fun enderIoMachineLimitMixinShouldTargetOnlyTheAbstractBase() {
        val source = mixinSource("late/enderio/EnderIOMachineInventoryLimitMixin.java")

        assertEquals(
            listOf("crazypants.enderio.base.machine.baselegacy.AbstractInventoryMachineEntity"),
            mixinTargets(source),
            "只允许抽象父类目标：该类不 implements IInventory，transformer 不会命中它，" +
                "mixin 是唯一容量来源；而 concrete 且 implements IInventory 的 TileEnchanter 由 transformer 覆盖",
        )
    }

    private fun mixinSource(relativePath: String): String = String(
        Files.readAllBytes(Paths.get("src/main/java/io/alexjoest/stackupup/mixin", relativePath)),
        Charsets.UTF_8,
    )

    private fun capacityGateMixinSources(): Set<String> {
        val mixinRoot = Paths.get("src/main/java/io/alexjoest/stackupup/mixin")
        return Files.walk(mixinRoot).use { stream ->
            stream
                .filter(Files::isRegularFile)
                .filter { it.toString().endsWith(".java") }
                .map { mixinRoot.relativize(it).toString().replace('\\', '/') }
                .filter { mixinSource(it).usesCapacityGate() }
                .collect(java.util.stream.Collectors.toSet())
        }
    }

    /**
     * 门判据只看**代码**，先剥离块注释与行注释再匹配。
     *
     * 回归背景：本判据原先直接喂原始文件文本，导致「注释里出现门字面量」也算命中。
     * `RetroSophisticatedBackpacksStackLimitMixin` 一度就是靠类注释里那句
     * `getInventoryCompatibilityStackSize(...)`（解释「刻意不用该 helper」）通过判据的——
     * 那是假绿：注释描述的是**不用**什么，不是真门。剥离后该文件仍靠真实的显式内联门命中，
     * 因此命中集合不缩小（28 → 28，实测）；若将来某个 mixin 剥离后掉出集合，说明它本来就没有
     * 真门，应当补真门或从清单移除，**不得放宽本判据**。
     */
    private fun String.usesCapacityGate(): Boolean {
        val code = codeOnly()
        return code.contains("StackLimitHooks.getInventoryCompatibilityStackSize(") ||
            code.contains("StackLimitHooks.getCoreInventoryStackSize(") ||
            // 显式内联门（isExpansionEnabled + isPrepared + shouldBypassInventoryStackLimit）是同一 fail-closed
            // 语义的另一种写法：用于「必须保留目标倍率/乘法结构，不能用兼容上限直接替换返回值」的容量 mixin
            // （VanillaCrafting/VanillaInventory/RSB）。这里显式承认该形态，避免它们在清单中漏检成假绿。
            (
                code.contains("InventoryStackLimitHook.isExpansionEnabled()") &&
                    code.contains("InventoryStackLimitHook.isPrepared()") &&
                    code.contains("shouldBypassInventoryStackLimit(")
                )
    }

    /** 剥离块注释与行注释，只留代码：注释里提到门字面量不代表真的有门（判据必须只看代码）。 */
    private fun String.codeOnly(): String = replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\n]*"), "")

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
}
