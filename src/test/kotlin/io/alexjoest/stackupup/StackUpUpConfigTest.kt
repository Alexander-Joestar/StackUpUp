package io.alexjoest.stackupup

import io.alexjoest.stackupup.rules.RuleMessageKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StackUpUpConfigTest {
    @Test
    fun configFacade_shouldExposeFlatRuntimeAccess() {
        assertThrows(NoSuchFieldException::class.java) {
            StackUpUpConfig::class.java.getDeclaredField("activeMaxStackSize")
        }

        val previousEnableDslRules = StackUpUpConfig.general.enableDslRules
        val previousTooltipStackDisplayMode = StackUpUpConfig.client.tooltipStackDisplayMode
        val previousMaxStackSize = StackUpUpConfig.maxStackSize
        val previousFontScaleMinimum = StackUpUpConfig.client.fontScaleMinimum
        val previousFontScaleMaximum = StackUpUpConfig.client.fontScaleMaximum

        try {
            StackUpUpConfig.general.enableDslRules = false
            StackUpUpConfig.client.tooltipStackDisplayMode = TooltipStackDisplayMode.ALWAYS
            StackUpUpConfig.maxStackSize = 65536
            StackUpUpConfig.client.fontScaleMinimum = 0.4
            StackUpUpConfig.client.fontScaleMaximum = 0.4

            assertFalse(StackUpUpConfig.general.enableDslRules)
            assertEquals(TooltipStackDisplayMode.ALWAYS, StackUpUpConfig.client.tooltipStackDisplayMode)
            assertEquals(65536, StackUpUpConfig.maxStackSize)
            assertEquals(65536, StackUpUpConfig.general.maxStackSize)
            assertEquals(0.4, StackUpUpConfig.client.fontScaleMinimum)
            assertEquals(0.4, StackUpUpConfig.client.fontScaleMaximum)

            StackUpUpConfig.general.maxStackSize = 131072
            assertEquals(131072, StackUpUpConfig.maxStackSize)
        } finally {
            StackUpUpConfig.general.enableDslRules = previousEnableDslRules
            StackUpUpConfig.client.tooltipStackDisplayMode = previousTooltipStackDisplayMode
            StackUpUpConfig.maxStackSize = previousMaxStackSize
            StackUpUpConfig.client.fontScaleMinimum = previousFontScaleMinimum
            StackUpUpConfig.client.fontScaleMaximum = previousFontScaleMaximum
        }
    }

    @Test
    fun publicIds_shouldUseStackupup() {
        assertEquals(StackUpUpIds.MOD_ID, StackUpUp.MOD_ID)
        assertEquals(StackUpUpIds.PUBLIC_ID, StackUpUp.PUBLIC_ID)
        assertEquals(StackUpUpIds.CONFIG_ID, StackUpUp.CONFIG_ID)
        assertEquals(StackUpUpIds.RULES_FILE_NAME, StackUpUp.RULES_FILE_NAME_PUBLIC)
        assertEquals(Tags.MOD_ID, StackUpUpIds.MOD_ID)
        assertEquals(Tags.MOD_NAME, StackUpUpIds.MOD_NAME)
        assertEquals(Tags.VERSION, StackUpUp.VERSION)
    }

    @Test
    fun idConstants_shouldBeCentralized() {
        assertEquals("stackupup", StackUpUpIds.MOD_ID)
        assertEquals("config.stackupup", StackUpUpIds.CONFIG_LANG_ROOT)
        assertEquals("commands.stackupup", StackUpUpIds.COMMAND_LANG_ROOT)
        assertEquals("message.stackupup", StackUpUpIds.MESSAGE_LANG_ROOT)
        assertEquals("config.stackupup.title", RuleMessageKey.CONFIG_TITLE.translationKey)
        assertEquals("io.alexjoest.stackupup.config.ConfigGuiFactory", StackUpUpIds.CONFIG_GUI_FACTORY_CLASS_NAME)
        assertEquals("commands.stackupup.reload.success", RuleMessageKey.COMMAND_RELOAD_SUCCESS.translationKey)
        assertEquals("message.stackupup.rule_complexity.rule_count", RuleMessageKey.RULE_COMPLEXITY_RULE_COUNT.translationKey)
        assertEquals("message.stackupup.rule_complexity.rule_length", RuleMessageKey.RULE_COMPLEXITY_RULE_LENGTH.translationKey)
        assertEquals("message.stackupup.rule_complexity.total_length", RuleMessageKey.RULE_COMPLEXITY_TOTAL_LENGTH.translationKey)
        assertEquals("message.stackupup.rule_limit.clamp", RuleMessageKey.RULE_LIMIT_CLAMP.translationKey)
        assertEquals("tooltip.stackupup.current_max", RuleMessageKey.TOOLTIP_CURRENT_MAX.translationKey)
        assertEquals("io/alexjoest/stackupup/StackLimitHooks", StackUpUpIds.STACK_LIMIT_HOOKS_INTERNAL_NAME)
    }

    @Test
    fun shouldNotExposeLegacyDslV1() {
        assertThrows(NoSuchMethodException::class.java) {
            StackUpUpConfig::class.java.getMethod("getScriptingActive")
        }
        assertThrows(NoSuchFieldException::class.java) {
            StackUpUpConfig.General::class.java.getDeclaredField("enableScripting")
        }
    }

    @Test
    fun craftingSlotLimit_shouldDefaultToVanillaAndRespectCustomValues() {
        assertThrows(NoSuchFieldException::class.java) {
            StackUpUpConfig::class.java.getDeclaredField("activeCraftingSlotLimit")
        }
        assertThrows(NoSuchMethodException::class.java) {
            StackUpUpConfig::class.java.getMethod("getCraftingSlotLimit")
        }

        val craftingSlotLimitField = StackUpUpConfig.Vanilla::class.java.getDeclaredField("craftingSlotLimit")
        assertTrue(craftingSlotLimitField.isAnnotationPresent(net.minecraftforge.common.config.Config.RequiresMcRestart::class.java))
        assertEquals(
            listOf(
                "0 = Keep vanilla crafting behavior; the crafting-specific Mixin is not registered.",
                "Positive values = With inventory expansion enabled, register the crafting-specific Mixin and use this configured upper limit.",
                "Changes require a game restart; switching to or from 0 updates Mixin registration only after restarting.",
            ),
            craftingSlotLimitField.getAnnotation(net.minecraftforge.common.config.Config.Comment::class.java).value.toList(),
        )

        val previousCraftingSlotLimit = StackUpUpConfig.compat.vanilla.craftingSlotLimit
        try {
            StackUpUpConfig.compat.vanilla.craftingSlotLimit = 64
            assertEquals(64, StackUpUpConfig.compat.vanilla.craftingSlotLimit)

            StackUpUpConfig.compat.vanilla.craftingSlotLimit = 0
            assertEquals(0, StackUpUpConfig.compat.vanilla.craftingSlotLimit)

            StackUpUpConfig.compat.vanilla.craftingSlotLimit = -1
            assertEquals(-1, StackUpUpConfig.compat.vanilla.craftingSlotLimit)

            StackUpUpConfig.compat.vanilla.craftingSlotLimit = 128
            assertEquals(128, StackUpUpConfig.compat.vanilla.craftingSlotLimit)
        } finally {
            StackUpUpConfig.compat.vanilla.craftingSlotLimit = previousCraftingSlotLimit
        }
    }

    @Test
    fun inventoryExpansion_shouldDefaultToBroadForNewConfig() {
        assertTrue(StackUpUpConfig.InventoryExpansion().enabled)
    }

    @Test
    fun inventoryStackLimitBlacklist_shouldDefaultEmptyAndAcceptModIdsOnly() {
        val blacklist = StackUpUpConfig.compat.inventoryStackLimitBlacklist
        val previousModIds = blacklist.modIds
        try {
            assertEquals(0, blacklist.modIds.size)

            blacklist.modIds = arrayOf("farmersdelight", "thermalexpansion")

            assertEquals(listOf("farmersdelight", "thermalexpansion"), blacklist.modIds.toList())
        } finally {
            blacklist.modIds = previousModIds
        }
    }
}
