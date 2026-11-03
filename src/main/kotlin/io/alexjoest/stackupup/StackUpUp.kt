package io.alexjoest.stackupup

import io.alexjoest.stackupup.config.ConfigMigration
import io.alexjoest.stackupup.rules.io.GateReloadCheck
import io.alexjoest.stackupup.rules.io.RuleFileLocator
import io.alexjoest.stackupup.rules.io.RuleReloadReport
import io.alexjoest.stackupup.rules.io.RuleSourceLocator
import io.alexjoest.stackupup.rules.io.RuleStateService
import net.minecraft.item.Item
import net.minecraftforge.common.MinecraftForge
import net.minecraftforge.common.config.Config
import net.minecraftforge.common.config.ConfigManager
import net.minecraftforge.event.RegistryEvent
import net.minecraftforge.fml.client.event.ConfigChangedEvent
import net.minecraftforge.fml.common.FMLCommonHandler
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.common.SidedProxy
import net.minecraftforge.fml.common.event.FMLPostInitializationEvent
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent
import net.minecraftforge.fml.common.event.FMLServerStartedEvent
import net.minecraftforge.fml.common.event.FMLServerStartingEvent
import net.minecraftforge.fml.common.eventhandler.EventPriority
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 用途：Forge 模组主类，负责生命周期编排与配置同步。 */
@Mod(
    modid = StackUpUpIds.MOD_ID,
    name = StackUpUpIds.MOD_NAME,
    version = StackUpUp.VERSION,
    dependencies = (
        "required-after:mixinbooter@[10.0,);required-after:forgelin_continuous@[2.1.0.0,);" +
            "after:modularui;" +
            "before:stackup;before:refinedstorage;before:mantle;before:ic2;" +
            "before:appliedenergistics2;before:actuallyadditions;" +
            "before:retrosophisticatedbackpacks"
        ),
    guiFactory = StackUpUpIds.CONFIG_GUI_FACTORY_CLASS_NAME,
)
class StackUpUp {
    private var hadPostInit: Boolean = false

    private var configDirectory: File? = null

    private fun handleConfigChanged() {
        ConfigManager.sync(CONFIG_ID, Config.Type.INSTANCE)
        // 迁移必须紧跟在 sync 之后：sync 会用 ConfigManager 缓存的内存模型整篇重写文件，
        // 放在它之前执行的迁移结果会被这次写盘还原。
        configFile()?.let { ConfigMigration.migrate(it, logger) }
        StackUpUpConfig.refreshStackCountColors()
        StackLimitHooks.refreshInventoryStackLimitBlacklist()
    }

    private fun configFile(): File? = configDirectory?.let { File(it, ConfigMigration.CONFIG_FILE_NAME) }

    @SubscribeEvent
    fun onConfigChanged(event: ConfigChangedEvent.OnConfigChangedEvent) {
        if (MOD_ID == event.modID && (event.configID == null || CONFIG_ID == event.configID)) {
            handleConfigChanged()
        }
    }

    @Mod.EventHandler
    fun preInit(event: FMLPreInitializationEvent) {
        logger = LogManager.getLogger()
        if (StackUpUpCore.isDisabledForConflict()) {
            MinecraftForge.EVENT_BUS.register(proxy)
            proxy?.markConflictDisabled(StackUpUpCore.conflictingMods())
            logger?.warn(
                "StackUpUp disabled itself early because conflicting stacking mods were detected: {}",
                StackUpUpCore.conflictingMods().joinToString(", "),
            )
            return
        }

        StackUpUpConfig.coremodActive = StackUpUpCore.isCoremodInjected()
        if (!StackUpUpConfig.coremodActive) {
            throw RuntimeException("Cannot load StackUpUp - coremod not present!")
        }

        // 自有不可变译表显式初始化：缺语言文件/缺键/重复键/坏格式在此 fail-fast，
        // 客户端与服务端共用同一入口，不依赖客户端事件。
        LocalizedMessages.initialize()

        RuleFileLocator.setConfigDirectory(event.modConfigurationDirectory)
        configDirectory = event.modConfigurationDirectory
        handleConfigChanged()

        MinecraftForge.EVENT_BUS.register(this)
        MinecraftForge.EVENT_BUS.register(proxy)
        proxy?.registerDevAutomation()
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onRegisterItems(@Suppress("UNUSED_PARAMETER") event: RegistryEvent.Register<Item>) {
        if (hadPostInit) {
            reload()
        }
    }

    @Mod.EventHandler
    fun postInit(@Suppress("UNUSED_PARAMETER") event: FMLPostInitializationEvent) {
        if (StackUpUpCore.isDisabledForConflict()) {
            return
        }
        RuleRuntimeCoordinator.syncExampleFiles()
        reload()
        hadPostInit = true
    }

    @Mod.EventHandler
    fun serverStarting(event: FMLServerStartingEvent) {
        if (StackUpUpCore.isDisabledForConflict()) {
            return
        }
        event.registerServerCommand(CommandStackUpUp())
    }

    @Mod.EventHandler
    fun serverStarted(@Suppress("UNUSED_PARAMETER") event: FMLServerStartedEvent) {
        if (StackUpUpCore.isDisabledForConflict()) {
            return
        }
        initWorldMarkdown()
        reload()
        val server = FMLCommonHandler.instance().minecraftServerInstance ?: return
        DevAutomationBridge.runServerAutomation(server)
    }

    private fun initWorldMarkdown() {
        val worldMarkdownFile = RuleSourceLocator.resolveWorldMarkdownFile() ?: return
        if (worldMarkdownFile.exists()) {
            return
        }
        val templateFile = File(RuleFileLocator.resolveRulesDirectory(), StackUpUpIds.RULES_FILE_NAME)
        if (!templateFile.exists()) {
            return
        }
        worldMarkdownFile.parentFile?.mkdirs()
        try {
            Files.copy(templateFile.toPath(), worldMarkdownFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (e: IOException) {
            logger?.warn("Failed to copy markdown template to world: {}", e.message)
        }
    }

    companion object {
        const val VERSION: String = Tags.VERSION
        const val MOD_ID: String = StackUpUpIds.MOD_ID
        const val CONFIG_ID: String = StackUpUpIds.CONFIG_ID
        const val PUBLIC_ID: String = StackUpUpIds.PUBLIC_ID
        const val RULES_FILE_NAME_PUBLIC: String = StackUpUpIds.RULES_FILE_NAME

        @SidedProxy(
            modId = MOD_ID,
            clientSide = StackUpUpIds.PROXY_CLIENT_CLASS_NAME,
            serverSide = StackUpUpIds.PROXY_COMMON_CLASS_NAME,
        )
        @JvmField
        var proxy: ProxyCommon? = null

        @JvmField
        var logger: Logger? = null

        private val stateService = RuleStateService(RuleSourceLocator::resolveWorldMarkdownFile)

        @JvmStatic
        @Synchronized
        fun getState(name: String): Boolean = stateService.getState(name) ?: run {
            logger?.warn("Cannot read state '{}' because world markdown storage is unavailable", name)
            false
        }

        @JvmStatic
        @Synchronized
        fun setState(name: String, value: Boolean): Boolean {
            val before = stateService.readStates() ?: run {
                logger?.warn("Cannot read current state set before writing '{}' because world markdown storage is unavailable", name)
                return false
            }
            val changed = stateService.setState(name, value) ?: run {
                logger?.warn("Cannot write state '{}' because world markdown storage is unavailable", name)
                return false
            }
            if (!changed) return false
            // 只有 gate 求值结果实际变化才重建规则缓存；无 gate 引用或结果不变时跳过 reload。
            val after = before + (name to value)
            val file = RuleSourceLocator.resolveWorldMarkdownFile()
            if (file == null || !GateReloadCheck.needsReload(file.readLines(Charsets.UTF_8), before, after)) {
                return true
            }
            reload()
            return true
        }

        @JvmStatic
        fun reload(): RuleReloadReport = RuleRuntimeCoordinator.reload().also { report ->
            proxy?.markRuleStatusDirty()
            logReloadReport(report)
        }

        private fun logReloadReport(report: RuleReloadReport) {
            val activeLogger = logger ?: return
            if (report.errors.isEmpty()) {
                activeLogger.info("Loaded {} DSL rules from {}", report.snapshot.rules.size, report.file.absolutePath)
            }
            report.errors.map { it.format() }.forEach(activeLogger::error)
            for (warning in report.warnings) {
                if (!StackUpUpConfig.general.ruleComplexityWarnings) {
                    continue
                }
                activeLogger.warn(warning.format())
            }
        }
    }
}
