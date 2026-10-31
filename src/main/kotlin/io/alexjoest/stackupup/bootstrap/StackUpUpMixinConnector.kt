package io.alexjoest.stackupup.bootstrap

import io.alexjoest.stackupup.StackUpUpCore
import io.alexjoest.stackupup.StackUpUpIds
import io.alexjoest.stackupup.core.InventoryExpansionStartupConfig
import io.alexjoest.stackupup.core.InventoryStackLimitHook
import net.minecraft.launchwrapper.Launch
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import org.spongepowered.asm.mixin.Mixins
import org.spongepowered.asm.mixin.connect.IMixinConnector
import zone.rong.mixinbooter.service.ModDiscoverer
import java.io.File
import java.util.Locale
import java.util.jar.JarFile

/**
 * MixinBooter 11.17 的 `IMixinConnector` 装载入口。
 *
 * `connect()` 通过 `Mixins.addConfiguration` 按当前冲突状态、模块表和 mod 在场探针注册
 * early/late 配置。容量配置额外受扩容开关、冲突状态和启动黑名单约束；Supergiant `ae2` 的
 * fallback 只检查已知 marker resource，不能证明一般的 mod 在场或归属。
 *
 * Sophisticated Core 是唯一按目标类 gate 的容量配置：普通 mod jar 不会在 connector 之前进入
 * `LaunchClassLoader` sources，因此资源探测失败后还要用 `ModDiscoverer.getModSources` 返回的
 * 已发现 source 逐条核对精确 `.class` 条目。
 *
 * 早期配置按顺序入队；某个入队操作失败时，之前成功入队的配置不会回滚，late 配置仍会继续处理。
 */
class StackUpUpMixinConnector : IMixinConnector {
    private val logger: Logger = LogManager.getLogger("stackupup.mixin.connector")

    override fun connect() {
        connectWith(
            conflicts = StackUpUpCore.ensureConflictState(),
            loadPolicy = { InventoryExpansionStartupConfig.load() },
            isClassPresent = { className -> isClassPresentForConnector(className) },
            discoveredModSources = { modId -> discoveredModSourcesForConnector(modId) },
        )
    }

    internal fun connectWith(
        conflicts: List<String>,
        loadPolicy: () -> InventoryExpansionStartupConfig.StartupPolicy,
        isModPresent: (String) -> Boolean = { modId -> isModPresentForConnector(modId) },
        queueConfiguration: (String) -> Unit = { config -> Mixins.addConfiguration(config) },
        isClassPresent: (String) -> Boolean = { true },
        discoveredModSources: (String) -> Set<File> = { modId -> discoveredModSourcesForConnector(modId) },
    ) {
        if (conflicts.isEmpty()) {
            val policy = loadPolicy()
            InventoryStackLimitHook.configureExpansionEnabled(policy.enabled)
            if (policy.enabled && policy.modIds.isNotEmpty()) {
                logger.info(
                    "Inventory capacity expansion enabled; blacklist modIds bypass matching owned-package inventories only: {}",
                    policy.modIds.joinToString(", "),
                )
            }
            connectEarly(conflicts, policy.craftingSlotLimit, queueConfiguration)
            connectLateWithClassicModules(
                conflicts = conflicts,
                isModPresent = isModPresent,
                blacklistedModIds = policy.modIds.toSet(),
                isClassPresent = isClassPresent,
                discoveredModSources = discoveredModSources,
                queueConfiguration = queueConfiguration,
            )
            return
        }

        connectEarly(conflicts, queueConfiguration = queueConfiguration)
        connectLateWithClassicModules(
            conflicts = conflicts,
            isModPresent = isModPresent,
            isClassPresent = isClassPresent,
            discoveredModSources = discoveredModSources,
            queueConfiguration = queueConfiguration,
        )
    }

    internal fun connectEarly(
        conflicts: List<String>,
        craftingSlotLimit: Int = 0,
        queueConfiguration: (String) -> Unit = { config -> Mixins.addConfiguration(config) },
    ) {
        if (!shouldQueueEarly(conflicts)) {
            return
        }
        try {
            queueConfiguration(StackUpUpIds.EARLY_MIXIN_CONFIG)
            queueConfiguration("mixins.stackupup.baseline.early.json")
            if (InventoryStackLimitHook.isExpansionEnabled() && craftingSlotLimit > 0) {
                queueConfiguration("mixins.stackupup.crafting.early.json")
            }
            if (InventoryStackLimitHook.isExpansionEnabled()) {
                queueConfiguration("mixins.stackupup.capacity.early.json")
            }
        } catch (e: Exception) {
            logger.error(
                "Early mixin configuration enqueue failed; previously queued early configs remain registered and late mixins continue",
                e,
            )
        }
    }

    internal fun connectLate(
        conflicts: List<String>,
        isModPresent: (String) -> Boolean = { modId -> isModPresentForConnector(modId) },
        blacklistedModIds: Set<String> = emptySet(),
        isClassPresent: (String) -> Boolean = { true },
        discoveredModSources: (String) -> Set<File> = { modId -> discoveredModSourcesForConnector(modId) },
        queueConfiguration: (String) -> Unit = { config -> Mixins.addConfiguration(config) },
    ) {
        connectLateInternal(
            conflicts = conflicts,
            isModPresent = isModPresent,
            blacklistedModIds = blacklistedModIds,
            includeClassic = false,
            queueConfiguration = queueConfiguration,
            isClassPresent = isClassPresent,
            discoveredModSources = discoveredModSources,
        )
    }

    internal fun connectLateWithClassicModules(
        conflicts: List<String>,
        isModPresent: (String) -> Boolean = { modId -> isModPresentForConnector(modId) },
        blacklistedModIds: Set<String> = emptySet(),
        isClassPresent: (String) -> Boolean = { true },
        discoveredModSources: (String) -> Set<File> = { modId -> discoveredModSourcesForConnector(modId) },
        queueConfiguration: (String) -> Unit = { config -> Mixins.addConfiguration(config) },
    ) {
        connectLateInternal(
            conflicts = conflicts,
            isModPresent = isModPresent,
            blacklistedModIds = blacklistedModIds,
            includeClassic = true,
            queueConfiguration = queueConfiguration,
            isClassPresent = isClassPresent,
            discoveredModSources = discoveredModSources,
        )
    }

    private fun connectLateInternal(
        conflicts: List<String>,
        isModPresent: (String) -> Boolean,
        blacklistedModIds: Set<String>,
        includeClassic: Boolean,
        queueConfiguration: (String) -> Unit,
        isClassPresent: (String) -> Boolean,
        discoveredModSources: (String) -> Set<File>,
    ) {
        val normalModules = if (includeClassic) modules + classicModules else modules
        val capacityBlacklist = blacklistedModIds
            .asSequence()
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter(String::isNotEmpty)
            .toSet()

        // Ordinary profiles carry safety and writer behavior. The capacity blacklist is deliberately
        // evaluated only in the separate capacity loop below.
        for ((config) in normalModules) {
            if (!shouldQueue(config, isModPresent, normalModules)) {
                continue
            }
            queueConfiguration(config)
        }
        if (!shouldQueueCapacity(conflicts)) {
            if (conflicts.isNotEmpty()) {
                logger.error(
                    "Capacity late mixin configs are NOT queued because conflicting stacking mods were detected [{}]",
                    conflicts.joinToString(", "),
                )
            }
            return
        }
        for ((config, modId) in capacityModules) {
            if (modId in capacityBlacklist) {
                logger.info("Skipping capacity mixin config '{}': mod '{}' is blacklisted", config, modId)
                continue
            }
            if (!shouldQueue(config, isModPresent, capacityModules, isClassPresent, discoveredModSources)) {
                continue
            }
            queueConfiguration(config)
        }
    }

    internal fun isClassPresentForConnector(className: String): Boolean {
        val resourceName = classEntryName(className)
        val classLoaders = listOfNotNull(
            Launch.classLoader,
            javaClass.classLoader,
            Thread.currentThread().contextClassLoader,
        ).distinct()
        return classLoaders.any { classLoader ->
            try {
                classLoader.getResource(resourceName) != null
            } catch (e: Throwable) {
                logger.warn("Class presence probe failed for '{}'", className, e)
                false
            }
        }
    }

    /**
     * 已发现 mod source 集合，直接取自 `ModDiscoverer.getModSources`，不扫描 mods 目录。
     *
     * connector 时机普通 mod jar 尚未进入 `LaunchClassLoader` sources，该集合是唯一的字节级证据；
     * 查询失败时返回空集合并记录原因，由调用方保持 fail-closed。
     */
    internal fun discoveredModSourcesForConnector(modId: String): Set<File> = try {
        ModDiscoverer.getModSources(modId)
    } catch (e: Throwable) {
        logger.warn(
            "Discovered mod source lookup failed for '{}'; required sources are treated as absent",
            modId,
            e,
        )
        emptySet()
    }

    internal fun isModPresentForConnector(
        modId: String,
        forgeProbe: () -> Boolean? = { safeForgeModPresence(modId) },
        cleanroomProbe: () -> Boolean = { cleanroomAe2Presence() },
    ): Boolean {
        if (modId != AE2_MOD_ID) {
            return ModDiscoverer.isModPresent(modId)
        }
        val forgePresence = try {
            forgeProbe()
        } catch (e: Throwable) {
            logger.warn(
                "ModDiscoverer presence probe for '{}' failed during connector initialization; trying Cleanroom marker probe",
                modId,
                e,
            )
            null
        }
        return when (forgePresence) {
            true -> true
            false, null -> try {
                cleanroomProbe()
            } catch (e: Throwable) {
                logger.warn(
                    "Cleanroom marker probe for '{}' failed; treating mod as absent",
                    modId,
                    e,
                )
                false
            }
        }
    }

    private fun safeForgeModPresence(modId: String): Boolean? = try {
        if (ModDiscoverer.isModPresent(modId)) true else null
    } catch (e: Throwable) {
        logger.warn(
            "ModDiscoverer presence probe for '{}' is unavailable during connector initialization; " +
                "trying Cleanroom marker probe",
            modId,
            e,
        )
        null
    }

    private fun cleanroomAe2Presence(): Boolean {
        val classLoaders = listOfNotNull(
            javaClass.classLoader,
            Thread.currentThread().contextClassLoader,
        ).distinct()
        if (AE2_SUPERGIANT_MARKERS.any { marker ->
                classLoaders.any { classLoader ->
                    try {
                        classLoader.getResource(marker) != null
                    } catch (e: Throwable) {
                        logger.warn("Cleanroom marker resource lookup failed for '{}'", marker, e)
                        false
                    }
                }
            }
        ) {
            return true
        }
        val minecraftHome: File = try {
            Launch.minecraftHome
        } catch (e: Throwable) {
            logger.warn("Unable to read Launch.minecraftHome for Cleanroom marker probe", e)
            return false
        }
        return listOf(
            File(minecraftHome, "mods"),
            File(File(minecraftHome, "mods"), "1.12.2"),
        ).distinct().any(::cleanroomJarDirectoryPresence)
    }

    private fun cleanroomJarDirectoryPresence(directory: File): Boolean {
        if (!directory.isDirectory) {
            return false
        }
        val candidates = try {
            directory.listFiles()
                ?.filter { file ->
                    file.isFile && (file.name.endsWith(".jar", ignoreCase = true) || file.name.endsWith(".zip", ignoreCase = true))
                }
                .orEmpty()
        } catch (e: Throwable) {
            logger.warn("Unable to list candidate mods in '{}' for Cleanroom marker probe", directory, e)
            return false
        }
        return candidates.any(::jarContainsAe2SupergiantMarker)
    }

    private fun jarContainsAe2SupergiantMarker(file: File): Boolean = try {
        JarFile(file).use { jar ->
            AE2_SUPERGIANT_MARKERS.any { marker -> jar.getEntry(marker) != null }
        }
    } catch (e: Throwable) {
        logger.debug("Unable to inspect '{}' for Cleanroom marker", file, e)
        false
    }

    /**
     * early 配置入队决策：冲突状态非空时拒绝所有 early 配置并记录原因；无冲突时允许入队。
     */
    internal fun shouldQueueEarly(conflicts: List<String>): Boolean {
        if (conflicts.isEmpty()) {
            return true
        }
        logger.error(
            "Early mixin config '{}' is NOT queued: conflicting stacking mods detected [{}]; " +
                "all early mixins disabled by conflict-disable design",
            StackUpUpIds.EARLY_MIXIN_CONFIG,
            conflicts.joinToString(", "),
        )
        return false
    }

    internal fun shouldQueueCapacity(conflicts: List<String>): Boolean = InventoryStackLimitHook.isExpansionEnabled() && conflicts.isEmpty()

    /**
     * 单配置装载决策：只允许模块表中登记的配置，并通过注入式谓词判断所需 mod 是否在场。
     */
    internal fun shouldQueue(config: String, isModPresent: (String) -> Boolean): Boolean = shouldQueue(config, isModPresent, modules)

    internal fun shouldQueue(
        config: String,
        isModPresent: (String) -> Boolean,
        registry: List<LateMixinModule>,
        isClassPresent: (String) -> Boolean = { true },
        discoveredModSources: (String) -> Set<File> = { modId -> discoveredModSourcesForConnector(modId) },
    ): Boolean {
        val module = registry.firstOrNull { it.config == config }
        if (module == null) {
            // 不在模块表的配置直接拒绝入队：放行会绕过 mod 在场检查并静默装载全部 late 配置。
            logger.error(
                "Refusing to queue unknown late mixin config '{}': not registered in the module table",
                config,
            )
            return false
        }
        if (!isModPresent(module.modId)) {
            // 所需 mod 缺失时跳过并留日志，两种配置前缀（普通与 required:false）走同一分支。
            logger.info("Skipping late mixin config '{}': required mod '{}' is not present", module.config, module.modId)
            return false
        }
        if (module.config == SOPHISTICATED_CORE_CAPACITY_CONFIG &&
            !sophisticatedCoreClassesPresent(module.modId, isClassPresent, discoveredModSources)
        ) {
            logger.info(
                "Skipping late mixin config '{}': required Sophisticated Core classes are not present in classloader probes or discovered '{}' mod sources",
                module.config,
                module.modId,
            )
            return false
        }
        return true
    }

    /**
     * 两个目标类必须同时在场：先查 classloader 三路资源（廉价路径），再查已发现 mod source 的精确条目。
     *
     * connector 时机普通 mod jar 通常尚未进入 `LaunchClassLoader` sources，资源探测失败不能直接判缺类。
     */
    private fun sophisticatedCoreClassesPresent(modId: String, isClassPresent: (String) -> Boolean, discoveredModSources: (String) -> Set<File>): Boolean =
        SOPHISTICATED_CORE_CLASSES.all(isClassPresent) ||
            isClassEntriesPresentInDiscoveredSources(modId, SOPHISTICATED_CORE_CLASSES, discoveredModSources)

    /**
     * 在 `ModDiscoverer` 已发现的该 mod source 中查找精确 `.class` 条目，同时支持 jar 与目录 source。
     *
     * 要求单个 source 同时包含全部目标类；空集合、缺任一条目与不可读 source 均 fail-closed。
     */
    internal fun isClassEntriesPresentInDiscoveredSources(
        modId: String,
        classNames: List<String>,
        sourcesLookup: (String) -> Set<File> = { id -> discoveredModSourcesForConnector(id) },
    ): Boolean {
        val sources = sourcesLookup(modId)
        if (sources.isEmpty()) {
            logger.warn(
                "No discovered mod sources for '{}'; required class entries '{}' cannot be verified",
                modId,
                classNames.joinToString(", "),
            )
            return false
        }
        for (source in sources) {
            if (sourceClassesPresent(source, classNames)) {
                logger.info("Discovered '{}' mod source '{}' contains all required class entries", modId, source)
                return true
            }
        }
        logger.warn(
            "No discovered '{}' mod source contains all required class entries: {}",
            modId,
            classNames.joinToString(", "),
        )
        return false
    }

    private fun sourceClassesPresent(source: File, classNames: List<String>): Boolean {
        val missing = if (source.isDirectory) {
            classNames.filterNot { className -> File(source, classEntryName(className)).isFile }
        } else {
            try {
                JarFile(source).use { jar ->
                    classNames.filter { className -> jar.getEntry(classEntryName(className)) == null }
                }
            } catch (e: Throwable) {
                logger.warn(
                    "Unable to read discovered mod source '{}' ({}) for class entry verification",
                    source,
                    if (source.exists()) "unreadable archive" else "missing path",
                    e,
                )
                return false
            }
        }
        if (missing.isNotEmpty()) {
            logger.info("Discovered mod source '{}' lacks class entries: {}", source, missing.joinToString(", "))
        }
        return missing.isEmpty()
    }

    private fun classEntryName(className: String): String = className.replace('.', '/') + ".class"

    internal data class LateMixinModule(val config: String, val modId: String)

    internal val modules: List<LateMixinModule> = listOf(
        LateMixinModule(StackUpUpIds.LATE_AE2_MIXIN_CONFIG, "appliedenergistics2"),
        LateMixinModule(StackUpUpIds.LATE_ENDERIO_MIXIN_CONFIG, "enderio"),
        LateMixinModule(StackUpUpIds.LATE_NUCLEARCRAFT_MIXIN_CONFIG, "nuclearcraft"),
        LateMixinModule(StackUpUpIds.LATE_GREGTECH_MIXIN_CONFIG, "gregtech"),
    )

    internal val classicModules: List<LateMixinModule> = listOf(
        LateMixinModule(StackUpUpIds.LATE_IC2_CLASSIC_MIXIN_CONFIG, StackUpUpIds.IC2_MOD_ID),
    )

    internal val capacityModules: List<LateMixinModule> = listOf(
        LateMixinModule("mixins.stackupup.capacity.late.ae2.json", "appliedenergistics2"),
        LateMixinModule("mixins.stackupup.capacity.late.ae2supergiant.json", "ae2"),
        LateMixinModule("mixins.stackupup.capacity.late.brandonscore.json", "brandonscore"),
        LateMixinModule("mixins.stackupup.capacity.late.actuallyadditions.json", "actuallyadditions"),
        LateMixinModule("mixins.stackupup.capacity.late.cyclopscore.json", "cyclopscore"),
        LateMixinModule("mixins.stackupup.capacity.late.enderio.json", "enderio"),
        LateMixinModule("mixins.stackupup.capacity.late.ic2.json", StackUpUpIds.IC2_MOD_ID),
        LateMixinModule("mixins.stackupup.capacity.late.mantle.json", "mantle"),
        LateMixinModule("mixins.stackupup.capacity.late.refinedstorage.json", "refinedstorage"),
        LateMixinModule("mixins.stackupup.capacity.late.integrateddynamics.json", "integrateddynamics"),
        LateMixinModule("mixins.stackupup.capacity.late.limelib.json", "limelib"),
        LateMixinModule("mixins.stackupup.capacity.late.immersiveengineering.json", "immersiveengineering"),
        LateMixinModule("mixins.stackupup.capacity.late.nuclearcraft.json", "nuclearcraft"),
        LateMixinModule("mixins.stackupup.capacity.late.colossalchests.json", "colossalchests"),
        LateMixinModule("mixins.stackupup.capacity.late.techreborn.json", "techreborn"),
        LateMixinModule("mixins.stackupup.capacity.late.rftools.json", "rftools"),
        LateMixinModule("mixins.stackupup.capacity.late.libnine.json", "libnine"),
        LateMixinModule(SOPHISTICATED_CORE_CAPACITY_CONFIG, "scorelegacy"),
        LateMixinModule("mixins.stackupup.capacity.late.retrosophisticatedbackpacks.json", "retro_sophisticated_backpacks"),
        LateMixinModule("mixins.stackupup.capacity.late.bdlib.json", "bdlib"),
    )

    init {
        val registeredConfigs = (modules + classicModules + capacityModules).map { it.config }
        check(registeredConfigs.size == registeredConfigs.toSet().size) {
            "Late Mixin config registered more than once: ${registeredConfigs.groupingBy { it }.eachCount().filterValues { it > 1 }.keys}"
        }
    }

    private companion object {
        private const val AE2_MOD_ID = "ae2"
        private const val SOPHISTICATED_CORE_CAPACITY_CONFIG = "mixins.stackupup.capacity.late.sophisticatedcore.json"
        private val SOPHISTICATED_CORE_CLASSES = listOf(
            "com.exiledradio.scorelegacy.inventory.InventoryHandler",
            "com.exiledradio.scorelegacy.util.InventoryHelper\$1",
        )
        private val AE2_SUPERGIANT_MARKERS = listOf(
            "ae2/api/inventories/InternalInventory.class",
            "ae2/util/inv/AppEngInternalInventory.class",
        )
    }
}
