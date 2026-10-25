package io.alexjoest.stackupup.dev

import io.alexjoest.stackupup.StackUpUpIds
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger

private val logger: Logger = LogManager.getLogger("stackupup.dev.automation")

private val DEV_AUTOMATION_MODES: Set<String> = setOf("client", "server", "both")

object DevAutomationConfig {
    private val settings: DevAutomationSettings = readSettings(System::getProperty)

    val enabled: Boolean = settings.enabled
    val mode: String = settings.mode
    val clientEnabled: Boolean = enabled && (mode == "client" || mode == "both")
    val serverEnabled: Boolean = enabled && (mode == "server" || mode == "both")
    val runServerMatrix: Boolean = settings.runServerMatrix
    val focus: String = settings.focus
    val autoShutdown: Boolean = settings.autoShutdown
    val failFast: Boolean = settings.failFast
    val clearInventoryBeforeGive: Boolean = settings.clearInventoryBeforeGive
    val worldFolder: String = settings.worldFolder
    val worldName: String = settings.worldName
    val itemId: String = settings.itemId
    val itemMeta: Int = settings.itemMeta
    val oreName: String = settings.oreName
    val tempRule: String = settings.tempRule
    val itemCount: Int = settings.itemCount
    val compatProbeIds: Set<String> = settings.compatProbeIds
    val targetedContainerSelector: String = settings.targetedContainerSelector

    /**
     * 客户端自动化：进入主菜单后触发一次完整资源重载（等价 F3+T 的 refreshResources 链路），
     * 供人工核对重载前后状态。
     */
    val resourceReload: Boolean = settings.resourceReload

    val builtInMatrix: List<DevProbeTargetSpec> =
        listOf(
            DevProbeTargetSpec(name = "IngotSteel", oreName = "ingotSteel", rule = "ore = ingotSteel -> 1024"),
            DevProbeTargetSpec(name = "PlateSteel", oreName = "plateSteel", rule = "ore = plateSteel -> 1024"),
            DevProbeTargetSpec(name = "DustSteel", oreName = "dustSteel", rule = "ore = dustSteel -> 1024"),
            DevProbeTargetSpec(
                name = "VacuumTube",
                itemId = "gregtech:meta_item_1",
                metadata = 516,
                rule = "item = gregtech:meta_item_1 && meta = 516 -> 512",
            ),
        )
}

/**
 * 矩阵场景规格。
 *
 * [rule] 是场景自带的临时 DSL 规则：矩阵模式下由驱动批量注入后再求值，
 * 与 `runServerAutoTestMatrix` 传入的空 `Rule` 参数配合，避免矩阵模式误走单场景临时规则注入。
 */
data class DevProbeTargetSpec(val name: String, val oreName: String? = null, val itemId: String? = null, val metadata: Int? = null, val rule: String? = null)

internal data class DevAutomationSettings(
    val enabled: Boolean,
    val mode: String,
    val runServerMatrix: Boolean,
    val autoShutdown: Boolean,
    val failFast: Boolean,
    val clearInventoryBeforeGive: Boolean,
    val worldFolder: String,
    val worldName: String,
    val itemId: String,
    val itemMeta: Int,
    val oreName: String,
    val tempRule: String,
    val itemCount: Int,
    val compatProbeIds: Set<String>,
    val resourceReload: Boolean,
    val targetedContainerSelector: String,
    val focus: String = "",
)

internal fun readSettings(getProperty: (String) -> String?): DevAutomationSettings {
    fun readSetting(key: String, defaultValue: String): String = getProperty("${StackUpUpIds.DEV_AUTOMATION_PREFIX}.$key")
        ?: getProperty("${StackUpUpIds.DEV_AUTOMATION_LEGACY_PREFIX}.$key")
        ?: defaultValue

    fun readEnabled(defaultValue: String): String = getProperty("${StackUpUpIds.DEV_AUTOMATION_PREFIX}.enabled")
        ?: getProperty(StackUpUpIds.DEV_AUTOMATION_PREFIX)
        ?: getProperty(StackUpUpIds.DEV_AUTOMATION_LEGACY_PREFIX)
        ?: defaultValue

    val enabled = readEnabled("false").toBoolean()
    val mode = readSetting("mode", "client")
    if (enabled && mode !in DEV_AUTOMATION_MODES) {
        logger.error(
            "Illegal dev automation mode '{}': expected one of [{}]; client and server automation stay disabled.",
            mode,
            DEV_AUTOMATION_MODES.joinToString(", "),
        )
    }

    return DevAutomationSettings(
        enabled = enabled,
        mode = mode,
        runServerMatrix = readSetting("matrix", "false").toBoolean(),
        autoShutdown = readSetting("autoShutdown", "true").toBoolean(),
        failFast = readSetting("failFast", "true").toBoolean(),
        clearInventoryBeforeGive = readSetting("clearInventoryBeforeGive", "true").toBoolean(),
        worldFolder = readSetting("worldFolder", StackUpUpIds.DEV_AUTOMATION_WORLD_FOLDER),
        worldName = readSetting("worldName", "StackUpUp 自动测试"),
        itemId = readSetting("item", ""),
        itemMeta = readSetting("meta", "11305").toIntOrNull() ?: 11305,
        oreName = readSetting("ore", "ingotSteel"),
        tempRule = readSetting("rule", "ore = ingotSteel -> 1024"),
        itemCount = readSetting("count", "128").toIntOrNull() ?: 128,
        compatProbeIds = parseRequestedProbeIds(readSetting("compat", "")),
        resourceReload = readSetting("resourceReload", "false").toBoolean(),
        targetedContainerSelector = readSetting(
            "targetedSelector",
            getProperty("${StackUpUpIds.DEV_AUTOMATION_PREFIX}.candidate")
                ?: getProperty("${StackUpUpIds.DEV_AUTOMATION_LEGACY_PREFIX}.candidate")
                ?: "",
        ),
        focus = readSetting("focus", ""),
    )
}

internal fun parseRequestedProbeIds(raw: String): Set<String> = raw.split(',')
    .map(String::trim)
    .map(String::lowercase)
    .filter(String::isNotEmpty)
    .toCollection(LinkedHashSet())

internal fun selectRequestedProbeIds(requestedIds: Set<String>, availableIds: List<String>): List<String> {
    if (requestedIds.isEmpty()) {
        return availableIds
    }
    return availableIds.filter { it in requestedIds }
}

internal fun unknownRequestedProbeIds(requestedIds: Set<String>, availableIds: List<String>): Set<String> {
    if (requestedIds.isEmpty()) {
        return emptySet()
    }
    val available = availableIds.toSet()
    return requestedIds.filterNot(available::contains).toCollection(LinkedHashSet())
}
