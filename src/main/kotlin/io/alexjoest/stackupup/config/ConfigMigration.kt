package io.alexjoest.stackupup.config

import net.minecraftforge.common.config.ConfigCategory
import net.minecraftforge.common.config.Configuration
import org.apache.logging.log4j.Logger
import java.io.File

internal interface ConfigFileView {
    fun keyNames(category: String): Set<String>

    fun childCategoryNames(category: String): Set<String>

    fun value(category: String, key: String): String
}

internal sealed interface ConfigMigrationAction {
    data class MoveProperty(val category: String, val key: String, val toCategory: String, val value: String) : ConfigMigrationAction

    data class RemoveProperty(val category: String, val key: String, val value: String) : ConfigMigrationAction

    data class RemoveCategory(val category: String) : ConfigMigrationAction
}

internal object ConfigMigration {
    const val CONFIG_FILE_NAME: String = "stackupup.cfg"

    private const val GENERAL_CATEGORY = "general"
    private const val VANILLA_CATEGORY = "compat.vanilla"
    private const val NUCLEARCRAFT_CATEGORY = "compat.nuclearcraft"
    private const val CRAFTING_SLOT_LIMIT_KEY = "craftingSlotLimit"

    private val NUCLEARCRAFT_UPGRADE_META: Map<String, Int> = mapOf(
        "speedUpgradeLimit" to 0,
        "energyUpgradeLimit" to 1,
    )

    /**
     * 只处理已确认失效的历史配置键，不做通用未知键清理。
     * 这里另起 `Configuration` 实例读写同一份文件，Forge 的 `ConfigManager` 会用它自己缓存的
     * 内存模型整篇重写文件，因此调用点必须位于那次 `ConfigManager.sync` 之后，否则迁移结果会被覆盖。
     *
     * `Configuration.load()` 不解析 `#` 注释行，从文件构造的 `Property` 注释为空，因此本次迁移
     * 一旦执行就会让文件丢失全部注解注释；下次启动 `ConfigManager.sync` 会重新写回，配置值不受影响。
     */
    fun migrate(configFile: File, logger: Logger?) {
        if (!configFile.isFile) {
            return
        }
        val configuration = Configuration(configFile)
        if (configuration.isChild) {
            logger?.warn(
                "配置迁移跳过：Forge 全局配置已启用（forge.cfg 的 general.enableGlobalConfig），{} 已并入 global.cfg，无法按独立文件迁移",
                CONFIG_FILE_NAME,
            )
            return
        }
        val actions = planMigrations(ForgeConfigFileView(configuration))
        if (actions.isEmpty()) {
            return
        }
        for (action in actions) {
            apply(configuration, action)
        }
        configuration.save()
        for (action in actions) {
            log(logger, action)
        }
        // Configuration.load() 不解析注释行，save() 写出的是无注释的内存模型，
        // 因此本次迁移会抹掉文件里的注解注释；下次启动 ConfigManager.sync 会按注解重新写回。
        logger?.info(
            "配置迁移：本次迁移重写了 {}，文件里的注释与空行会在下次启动时由 Forge 按 @Config.Comment 重新生成，配置值不受影响",
            CONFIG_FILE_NAME,
        )
    }

    internal fun planMigrations(view: ConfigFileView): List<ConfigMigrationAction> {
        val actions = mutableListOf<ConfigMigrationAction>()
        planCraftingSlotLimitMigration(view, actions)
        planNuclearCraftUpgradeLimitMigration(view, actions)
        return actions
    }

    private fun planCraftingSlotLimitMigration(view: ConfigFileView, actions: MutableList<ConfigMigrationAction>) {
        val staleKey = matchingKey(view, GENERAL_CATEGORY, CRAFTING_SLOT_LIMIT_KEY) ?: return
        val staleValue = view.value(GENERAL_CATEGORY, staleKey)
        val targetKey = matchingKey(view, VANILLA_CATEGORY, CRAFTING_SLOT_LIMIT_KEY)
        actions += if (targetKey == null) {
            ConfigMigrationAction.MoveProperty(GENERAL_CATEGORY, staleKey, VANILLA_CATEGORY, staleValue)
        } else {
            ConfigMigrationAction.RemoveProperty(GENERAL_CATEGORY, staleKey, staleValue)
        }
    }

    private fun planNuclearCraftUpgradeLimitMigration(view: ConfigFileView, actions: MutableList<ConfigMigrationAction>) {
        val keys = view.keyNames(NUCLEARCRAFT_CATEGORY)
        val staleKeys = keys.filter { key -> NUCLEARCRAFT_UPGRADE_META.keys.any { it.equals(key, ignoreCase = true) } }
        for (key in staleKeys) {
            actions += ConfigMigrationAction.RemoveProperty(NUCLEARCRAFT_CATEGORY, key, view.value(NUCLEARCRAFT_CATEGORY, key))
        }
        if (staleKeys.isEmpty()) {
            return
        }
        if (keys.any { it !in staleKeys }) {
            return
        }
        if (view.childCategoryNames(NUCLEARCRAFT_CATEGORY).isNotEmpty()) {
            return
        }
        actions += ConfigMigrationAction.RemoveCategory(NUCLEARCRAFT_CATEGORY)
    }

    private fun matchingKey(view: ConfigFileView, category: String, key: String): String? =
        view.keyNames(category).firstOrNull { it.equals(key, ignoreCase = true) }

    private fun upgradeMeta(key: String): Int? = NUCLEARCRAFT_UPGRADE_META.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    private fun apply(configuration: Configuration, action: ConfigMigrationAction) {
        when (action) {
            is ConfigMigrationAction.MoveProperty -> check(configuration.moveProperty(action.category, action.key, action.toCategory)) {
                "配置迁移失败：无法把 ${action.category}.${action.key} 移动到 ${action.toCategory}"
            }
            is ConfigMigrationAction.RemoveProperty -> check(configuration.getCategory(action.category).remove(action.key) != null) {
                "配置迁移失败：${action.category}.${action.key} 在执行时已不存在"
            }
            is ConfigMigrationAction.RemoveCategory -> configuration.removeCategory(configuration.getCategory(action.category))
        }
    }

    private fun log(logger: Logger?, action: ConfigMigrationAction) {
        val sink = logger ?: return
        when (action) {
            is ConfigMigrationAction.MoveProperty -> sink.info(
                "配置迁移：{}.{} = {} 已移动到 {}.{}",
                action.category,
                action.key,
                action.value,
                action.toCategory,
                action.key,
            )
            is ConfigMigrationAction.RemoveProperty -> {
                val meta = upgradeMeta(action.key)
                if (action.category == NUCLEARCRAFT_CATEGORY && meta != null) {
                    sink.warn(
                        "配置迁移：移除 {}.{} = {}。该配置项已删除，升级物品上限已改用规则 " +
                            "item = nuclearcraft:upgrade@0 -> 64 与 item = nuclearcraft:upgrade@1 -> 64（放在通配规则之后）；" +
                            "缺少这两条规则时，通配规则会把 nuclearcraft:upgrade@{} 的上限抬到通配值",
                        action.category,
                        action.key,
                        action.value,
                        meta,
                    )
                } else {
                    sink.info(
                        "配置迁移：移除已失效的 {}.{} = {}；该键已由 {}.{} 取代，当前生效的键值保持不变",
                        action.category,
                        action.key,
                        action.value,
                        VANILLA_CATEGORY,
                        CRAFTING_SLOT_LIMIT_KEY,
                    )
                }
            }
            is ConfigMigrationAction.RemoveCategory ->
                sink.info("配置迁移：{} 段已无剩余配置项，已从配置文件中移除", action.category)
        }
    }
}

/**
 * `Configuration.getCategory` 在段不存在时会创建空段并把文件标记为已改动，因此每次查询都先走 `hasCategory`。
 */
internal class ForgeConfigFileView(private val configuration: Configuration) : ConfigFileView {
    override fun keyNames(category: String): Set<String> =
        if (configuration.hasCategory(category)) configuration.getCategory(category).propertyNames else emptySet()

    override fun childCategoryNames(category: String): Set<String> = if (configuration.hasCategory(category)) {
        configuration.getCategory(category).children.map { it.name }.toSet()
    } else {
        emptySet()
    }

    override fun value(category: String, key: String): String =
        if (configuration.hasCategory(category)) configuration.getCategory(category).get(key)?.string ?: "" else ""

    // Kotlin 把 ConfigCategory 视为 java.util.Map 并隐藏其 keySet()，这里用 Map 视图取键名。
    private val ConfigCategory.propertyNames: Set<String>
        get() = (this as Map<String, *>).keys
}
