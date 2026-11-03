package io.alexjoest.stackupup

import net.minecraftforge.common.config.Config

@Config(modid = StackUpUp.CONFIG_ID, name = StackUpUp.PUBLIC_ID, category = "")
@Config.LangKey(StackUpUpIds.CONFIG_LANG_ROOT)
object StackUpUpConfig {
    @JvmField
    @Config.Ignore
    var coremodActive: Boolean = false

    var maxStackSize: Int
        get() = general.maxStackSize
        set(value) {
            general.maxStackSize = value
        }

    internal fun refreshStackCountColors() {
        client.stackCountColorKRgb = parseStackCountColor("stackCountColorK", client.stackCountColorKHex)
        client.stackCountColorMRgb = parseStackCountColor("stackCountColorM", client.stackCountColorMHex)
        client.stackCountColorBRgb = parseStackCountColor("stackCountColorB", client.stackCountColorBHex)
    }

    private fun parseStackCountColor(name: String, value: String): Int {
        require(value.length == 7 && value[0] == '#' && value.drop(1).all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            "client.$name must use #RRGGBB"
        }
        return value.substring(1).toInt(16)
    }

    @JvmField
    @Config.Name("general")
    @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.general.name")
    val general: General = General()

    @JvmField
    @Config.Name("compat")
    @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.name")
    val compat: Compat = Compat()

    @JvmField
    @Config.Name("client")
    @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.name")
    val client: Client = Client()

    @JvmField
    @Config.Name("debug")
    @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.debug.name")
    val debug: Debug = Debug()

    class General {
        @JvmField
        @Config.Comment("Enable the DSL v2 rules file.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.general.enableDslRules.name")
        @Config.RequiresMcRestart
        var enableDslRules: Boolean = true

        @JvmField
        @Config.Comment("Warn when the ruleset becomes unusually large or long.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.general.ruleComplexityWarnings.name")
        var ruleComplexityWarnings: Boolean = true

        @JvmField
        @Config.Comment("Global compatibility upper bound used when a code path has no item stack context.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.general.maxStackSize.name")
        @Config.RangeInt(min = 1, max = Int.MAX_VALUE)
        var maxStackSize: Int = 64
    }

    class Compat {
        @JvmField
        @Config.Name("inventoryExpansion")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.inventoryExpansion.name")
        val inventoryExpansion: InventoryExpansion = InventoryExpansion()

        @JvmField
        @Config.Name("vanilla")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.vanilla.name")
        val vanilla: Vanilla = Vanilla()

        @JvmField
        @Config.Name("inventoryStackLimitBlacklist")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.inventoryStackLimitBlacklist.name")
        val inventoryStackLimitBlacklist: InventoryStackLimitBlacklist = InventoryStackLimitBlacklist()
    }

    class InventoryExpansion {
        @JvmField
        @Config.Comment(
            "Enable broad third-party inventory and optional capacity compatibility expansion by default. Set false only as a restart-time emergency fallback; vanilla player/container stack-rule support remains enabled. Changes require a game restart.",
        )
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.inventoryExpansion.enabled.name")
        @Config.RequiresMcRestart
        var enabled: Boolean = true
    }

    class InventoryStackLimitBlacklist {
        @JvmField
        @Config.Comment(
            "Forge mod IDs whose actual owned-package receivers or supported public owners bypass capacity expansion. Empty is a no-op; unlisted mods remain eligible. Superclass/interface ownership alone does not exclude addons. Shared creator, private delegate and receiverless constructor ownership remain UNKNOWN. Changes require a restart.",
        )
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.inventoryStackLimitBlacklist.modIds.name")
        @Config.RequiresMcRestart
        var modIds: Array<String> = emptyArray()
    }

    class Vanilla {
        @JvmField
        @Config.Comment(
            value = [
                "0 = Keep vanilla crafting behavior; the crafting-specific Mixin is not registered.",
                "Positive values = With inventory expansion enabled, register the crafting-specific Mixin and use this configured upper limit.",
                "Changes require a game restart; switching to or from 0 updates Mixin registration only after restarting.",
            ],
        )
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.compat.vanilla.craftingSlotLimit.name")
        @Config.RangeInt(min = 0)
        @Config.RequiresMcRestart
        var craftingSlotLimit: Int = 64
    }

    class Client {
        @JvmField
        @Config.Comment("Tooltip stack display mode.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.tooltipStackDisplayMode.name")
        var tooltipStackDisplayMode: TooltipStackDisplayMode = TooltipStackDisplayMode.ADVANCED

        @JvmField
        @Config.Comment("RGB color for stack counts from 1,000 to 999,999, formatted as #RRGGBB.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.stackCountColorK.name")
        var stackCountColorKHex: String = "#FFFF55"

        @JvmField
        @Config.Ignore
        var stackCountColorKRgb: Int = 0xFFFF55

        @JvmField
        @Config.Comment("RGB color for stack counts from 1,000,000 to 999,999,999, formatted as #RRGGBB.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.stackCountColorM.name")
        var stackCountColorMHex: String = "#55FFFF"

        @JvmField
        @Config.Ignore
        var stackCountColorMRgb: Int = 0x55FFFF

        @JvmField
        @Config.Comment("RGB color for stack counts from 1,000,000,000, formatted as #RRGGBB.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.stackCountColorB.name")
        var stackCountColorBHex: String = "#FF55FF"

        @JvmField
        @Config.Ignore
        var stackCountColorBRgb: Int = 0xFF55FF

        @JvmField
        @Config.Comment("Minimum scale used when stack counts are squeezed into slot overlays.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.fontScaleMinimum.name")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        var fontScaleMinimum: Double = 0.6

        @JvmField
        @Config.Comment("Maximum scale used when stack counts are squeezed into slot overlays.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.fontScaleMaximum.name")
        @Config.RangeDouble(min = 0.0, max = 1.0)
        var fontScaleMaximum: Double = 0.6

        @JvmField
        @Config.Comment("Use smooth scaling for slot count text instead of stepped scaling.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.fontScaleLinear.name")
        var fontScaleLinear: Boolean = false

        @JvmField
        @Config.Comment("Display stack counts using capped compact text (e.g. 1.5K, 0.1M, 2.1B) before fitting and any font scaling.")
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.client.alwaysCompactNumbers.name")
        var alwaysCompactNumbers: Boolean = false
    }

    class Debug {
        @JvmField
        @Config.Comment(
            "Diagnostic only: log every container merge slot limit resolution with both sides' inputs and the resolved value. Leave off in normal play; it is only meant to trace a single reproduction.",
        )
        @Config.LangKey("${StackUpUpIds.CONFIG_LANG_ROOT}.debug.mergeLimitTrace.name")
        var mergeLimitTrace: Boolean = false
    }
}

enum class TooltipStackDisplayMode {
    OFF,
    ALWAYS,
    ADVANCED,
}
