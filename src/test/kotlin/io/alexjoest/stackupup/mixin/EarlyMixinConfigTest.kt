package io.alexjoest.stackupup.mixin

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Paths

/**
 * 结构检查（非行为验证）：核对 early mixin 配置与注入形态的静态不变量。
 * 行为等价由 StackLimitHooksTest / VanillaInventoryConservationTest 等行为测试承担。
 */
class EarlyMixinConfigTest {

    private fun readSource(relativePath: String) = String(
        Files.readAllBytes(Paths.get(relativePath)),
        StandardCharsets.UTF_8,
    )

    private fun readMixinSource(relativePath: String) = readSource("src/main/java/io/alexjoest/stackupup/mixin/early/$relativePath")

    @Test
    fun earlyConfig_shouldIncludeMigratedFixedTargets() {
        val content = readSource("src/main/resources/mixins.stackupup.early.json")
        val capacityContent = readSource("src/main/resources/mixins.stackupup.capacity.early.json")
        val craftingContent = readSource("src/main/resources/mixins.stackupup.crafting.early.json")

        listOf("ItemStackNbtMixin", "EntityItemMergeMixin", "RenderItemMixin").forEach {
            assertTrue(content.contains(it), "$it missing from early config")
        }
        val baseline = readSource("src/main/resources/mixins.stackupup.baseline.early.json")
        listOf(
            "ContainerMixin",
            "SlotLimitMixin",
            "InventoryPlayerAddResourceMixin",
            "InventoryWriteLimitMixin",
            "SlotItemHandlerMixin",
            "VanillaInventoryLimitMixin",
            "EntityEquipmentInventoryLimitMixin",
        ).forEach {
            assertTrue(baseline.contains(it), "$it missing from baseline early config")
            assertFalse(capacityContent.contains("\"$it\""), "$it must not depend on compatibility expansion")
        }
        assertTrue(capacityContent.contains("ForgeItemHandlerLimitMixin"))
        assertTrue(craftingContent.contains("\"VanillaCraftingInventoryLimitMixin\""))
        assertFalse(baseline.contains("\"VanillaCraftingInventoryLimitMixin\""))
        assertFalse(capacityContent.contains("\"VanillaCraftingInventoryLimitMixin\""))
    }

    @Test
    fun craftingInventoryMixin_shouldUseConfiguredLimitWithoutRuntimeZeroFallback() {
        val source = readMixinSource("VanillaCraftingInventoryLimitMixin.java")

        assertTrue(source.contains("InventoryCrafting.class"))
        assertTrue(source.contains("InventoryCraftResult.class"))
        assertTrue(source.contains("StackLimitHooks.getCoreInventoryStackSize"))
        assertTrue(source.contains("Math.min(compatibilityLimit, StackUpUpConfig.compat.vanilla.craftingSlotLimit)"))
        assertFalse(source.contains("craftingSlotLimit <= 0"))
    }

    @Test
    fun inventoryWriteLimit_shouldStayOnBaselineAndUseItemAwareWriteLimit() {
        val source = readMixinSource("InventoryWriteLimitMixin.java")

        assertTrue(source.contains("TileEntityLockableLoot.class"))
        assertTrue(source.contains("setInventorySlotContents(ILnet/minecraft/item/ItemStack;)V"))
        assertTrue(source.contains("resolveInventoryWriteLimit"))
        assertFalse(source.contains("isExpansionEnabled"))
    }

    @Test
    fun slotLimit_shouldFailClosedForCoFHNullInventoryUpgradeSlots() {
        val source = readMixinSource("SlotLimitMixin.java")
        val nullGuard = "        if (self.inventory == null) {\n" +
            "            return original;\n" +
            "        }"
        val nullGuardIndex = source.indexOf(nullGuard)
        val specialInventoryHelperIndex = source.indexOf("StackLimitHooks.isSpecialContainerInventory")
        val placementHelperIndex = source.indexOf("StackLimitHooks.resolvePlacementSlotLimit")

        assertTrue(nullGuardIndex >= 0, "SlotLimitMixin must return the original limit for null-inventory slots")
        assertTrue(
            specialInventoryHelperIndex > nullGuardIndex,
            "null-inventory upgrade slots must return before entering the Kotlin helper",
        )
        assertTrue(
            placementHelperIndex > nullGuardIndex,
            "null-inventory upgrade slots must return before resolving placement limits",
        )
    }

    @Test
    fun slotLimit_shouldKeepNormalInventoryAsPlacementLimitTarget() {
        val source = readMixinSource("SlotLimitMixin.java")
        val normalInventoryCall = "        return StackLimitHooks.resolvePlacementSlotLimit(\n" +
            "            stack,\n" +
            "            self.inventory,\n" +
            "            original,\n" +
            "            self.inventory.getInventoryStackLimit()\n" +
            "        )"

        assertTrue(
            source.contains(normalInventoryCall),
            "normal inventory slots must retain the receiver-aware placement limit call",
        )
    }

    @Test
    fun earlyConfig_shouldSeparateClientFromServerMixins() {
        val content = readSource("src/main/resources/mixins.stackupup.early.json")
        val mixins = content.substringAfter("\"mixins\": [").substringBefore("],")
        val client = content.substringAfter("\"client\": [").substringBefore("]")

        listOf("RenderEntityItemMixin", "RenderItemMixin", "NetHandlerPlayClientMixin").forEach { name ->
            assertTrue(client.contains(name), "$name should be in client section")
            assertFalse(mixins.contains(name), "$name should not be in mixins section")
        }
    }

    @Test
    fun containerMixin_shouldHaveOnlyMergeLimitWrapper() {
        val source = readMixinSource("ContainerMixin.java")

        // merge limit wrapper is the only remaining logic
        assertTrue(source.contains("ContainerInsertHooks.resolveMergeSlotLimit"))
        assertTrue(source.contains("useItemAwareMergeLimit"))
        assertFalse(source.contains("putStack"))
        assertFalse(source.contains("shrinkCursorByAcceptedSlotGrowth"))
        assertFalse(source.contains("InventoryPlayer"))
    }

    @Test
    fun playerPickup_shouldClampWriteBySourceStack() {
        val source = readMixinSource("InventoryPlayerAddResourceMixin.java")

        assertTrue(source.contains("canMergeStacks"))
        assertTrue(source.contains("addResource"))
        assertFalse(source.contains("usePickedItemLimit"), "无行为效果的 getMaxStackSize 注入应移除")
        assertTrue(source.contains("getInventoryStackLimit()I"))
        assertTrue(source.contains("resolveInventoryClampLimit"))
        assertTrue(source.contains("(InventoryPlayer) (Object) this"))
    }

    @Test
    fun inventoryHelper_shouldReadDynamicLimitOnceAndPreserveSplitRange() {
        val source = readMixinSource("InventoryHelperMixin.java")

        assertEquals(1, source.split("stack.getMaxStackSize()").size - 1)
        assertTrue(source.contains("(itemMaxStackSize + 7) / 8"))
        assertTrue(source.contains("(itemMaxStackSize + 1) / 2"))
        assertTrue(source.contains("stack.getCount() <= MIN_SPLIT_THRESHOLD"))
        assertTrue(source.contains("stack.splitStack("))
    }

    @Test
    fun entityMerge_shouldUseLargerDynamicLimit() {
        val source = readMixinSource("EntityItemMergeMixin.java")

        assertTrue(source.contains("combineItems"))
        assertTrue(source.contains("getMaxStackSize()I"))
        assertTrue(source.contains("Math.max"))
    }

    @Test
    fun resolveInventoryClampLimit_shouldKeepTwoCallSites() {
        // P0 事实 c：迁移后 resolveInventoryClampLimit 调用方仍为 2（useMergeLimit + usePickedStackLimit）。
        val source = readMixinSource("InventoryPlayerAddResourceMixin.java")

        assertEquals(2, source.split("resolveInventoryClampLimit").size - 1, "resolveInventoryClampLimit 调用次数应保持 2")
        assertEquals(2, source.split("(InventoryPlayer) (Object) this").size - 1, "两个生产 clamp 调用都必须传入 InventoryPlayer receiver")
    }

    @Test
    fun migratedMixin_shouldNotUseRedirectOrOverwrite() {
        // T14.7 M1/M2：@Redirect -> @ModifyExpressionValue 后不得回退到 @Redirect/@Overwrite。
        listOf("EntityItemMergeMixin.java", "InventoryPlayerAddResourceMixin.java").forEach { name ->
            val source = readMixinSource(name)

            assertFalse(source.contains("@Redirect"), "$name 不应使用 @Redirect")
            assertFalse(source.contains("@Overwrite"), "$name 不应使用 @Overwrite")
        }
    }

    @Test
    fun clientSlotSyncHooks_shouldRestoreEmptySlotsFromTransmittedStacks() {
        val source = readSource("src/main/kotlin/io/alexjoest/stackupup/ClientSlotSyncHooks.kt")

        assertTrue(source.contains("currentStack.isEmpty"))
        assertTrue(source.contains("putStack(restored)"))
    }

    @Test
    fun clientSlotSyncMixin_shouldRepairPacketsOnly() {
        val source = readMixinSource("NetHandlerPlayClientMixin.java")

        assertTrue(source.contains("handleSetSlot"))
        assertTrue(source.contains("handleWindowItems"))
        assertTrue(source.contains("restoreContainerSlotStackCount"))
    }
}
