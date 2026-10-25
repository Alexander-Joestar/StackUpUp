package io.alexjoest.stackupup

import io.alexjoest.stackupup.diagnostic.InspectSelector
import io.alexjoest.stackupup.diagnostic.InspectionReport
import io.alexjoest.stackupup.diagnostic.InventoryInspection
import io.alexjoest.stackupup.rules.RuleMessageKey
import io.alexjoest.stackupup.rules.io.RuleFeedback
import net.minecraft.command.CommandBase
import net.minecraft.command.CommandException
import net.minecraft.command.ICommandSender
import net.minecraft.command.WrongUsageException
import net.minecraft.entity.EntityLivingBase
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.server.MinecraftServer
import net.minecraft.util.EnumHand
import net.minecraft.util.math.BlockPos
import net.minecraft.util.text.TextComponentTranslation
import java.awt.Desktop
import java.io.IOException
import javax.annotation.Nullable

/**
 * `/stackupup` 管理命令。
 *
 * 状态读写以函数注入，便于测试命令层而不绑定真实世界文件。
 */
class CommandStackUpUp internal constructor(
    private val getState: (String) -> Boolean = StackUpUp::getState,
    private val setState: (String, Boolean) -> Unit = StackUpUp::setState,
    private val inspect: (ICommandSender, InspectSelector) -> InspectionReport = { sender, selector -> InventoryInspection.loaded().inspect(sender, selector) },
) : CommandBase() {
    private val subcommands = arrayOf(SUBCOMMAND_RELOAD, SUBCOMMAND_EDIT, SUBCOMMAND_STATE, "inspect", SUBCOMMAND_CACHE)

    constructor() : this(StackUpUp::getState, StackUpUp::setState)

    override fun getName(): String = StackUpUpIds.MOD_ID

    override fun getAliases(): MutableList<String> = mutableListOf()

    override fun getRequiredPermissionLevel(): Int = 4

    override fun getUsage(sender: ICommandSender): String = RuleMessageKey.COMMAND_USAGE.translationKey

    @Throws(CommandException::class)
    override fun execute(server: MinecraftServer, sender: ICommandSender, args: Array<out String>) {
        executeArguments(sender, args)
    }

    /**
     * Forge 已路由到本命令后分发 `/stackupup` 参数。
     * 独立出来便于不依赖 MinecraftServer 实例验证参数行为。
     */
    internal fun executeArguments(sender: ICommandSender, args: Array<out String>) {
        when (args.getOrNull(0)) {
            SUBCOMMAND_RELOAD -> emitReloadFeedback(sender)
            SUBCOMMAND_EDIT -> openRulesFile(sender)
            SUBCOMMAND_STATE -> handleStateCommand(sender, args)
            SUBCOMMAND_INSPECT -> handleInspectCommand(sender, args)
            SUBCOMMAND_CACHE -> handleCacheCommand(sender, args)
            else -> throw WrongUsageException(getUsage(sender))
        }
    }

    override fun getTabCompletions(
        server: MinecraftServer,
        sender: ICommandSender,
        args: Array<out String>,
        @Nullable targetPos: BlockPos?,
    ): MutableList<String> = completeArguments(args)

    /**
     * 生成命令参数补全，不依赖 Forge server 上下文。
     */
    internal fun completeArguments(args: Array<out String>): MutableList<String> = when (args.size) {
        1 -> getListOfStringsMatchingLastWord(args, *subcommands)
        2 -> when (args[0]) {
            SUBCOMMAND_STATE -> getListOfStringsMatchingLastWord(args, STATE_ACTION_GET, STATE_ACTION_SET)
            SUBCOMMAND_INSPECT -> getListOfStringsMatchingLastWord(args, "slot", "block")
            SUBCOMMAND_CACHE -> getListOfStringsMatchingLastWord(args, CACHE_ACTION_SET, CACHE_ACTION_CLEAR, CACHE_ACTION_LIST)
            else -> mutableListOf()
        }
        3 -> when {
            args[0] == SUBCOMMAND_STATE && args[1] == STATE_ACTION_SET -> getListOfStringsMatchingLastWord(args, STATE_VALUE_TRUE, STATE_VALUE_FALSE)
            args[0] == SUBCOMMAND_INSPECT && args[1] == "slot" -> mutableListOf()
            args[0] == SUBCOMMAND_INSPECT && args[1] == "block" -> mutableListOf()
            else -> mutableListOf()
        }
        6 -> if (args[0] == SUBCOMMAND_INSPECT && args[1] == "block") {
            getListOfStringsMatchingLastWord(args, "none", "down", "up", "north", "south", "west", "east")
        } else {
            mutableListOf()
        }
        7 -> if (args[0] == SUBCOMMAND_INSPECT && args[1] == "block") getListOfStringsMatchingLastWord(args, "slot") else mutableListOf()
        else -> mutableListOf()
    }

    private fun handleInspectCommand(sender: ICommandSender, args: Array<out String>) {
        if (!sender.canUseCommand(4, getName())) throw CommandException(RuleMessageKey.COMMAND_INSPECT_PERMISSION.translationKey)
        val selector = try {
            InspectSelector.parse(args)
        } catch (e: IllegalArgumentException) {
            throw WrongUsageException(RuleMessageKey.COMMAND_INSPECT_USAGE.translationKey)
        }
        val report = inspect(sender, selector)
        sender.reply(RuleMessageKey.COMMAND_INSPECT_HEADER.translationKey, report.slots.size)
        report.objects.forEach { observed ->
            val owner = observed.confirmedModId ?: "UNKNOWN [${observed.modCandidates.joinToString(",")}]"
            sender.reply(RuleMessageKey.COMMAND_INSPECT_OBJECT.translationKey, observed.id, observed.role, observed.identity, owner)
        }
        report.slots.forEach { slot ->
            sender.reply(
                RuleMessageKey.COMMAND_INSPECT_SLOT.translationKey,
                slot.index,
                slot.backingIndex,
                slot.slotObjectId ?: "UNKNOWN",
                slot.receiverObjectId,
            )
        }
        if (report.unknownDelegate) sender.reply(RuleMessageKey.COMMAND_INSPECT_DELEGATE_UNKNOWN.translationKey)
        if (report.omittedSlots > 0) sender.reply(RuleMessageKey.COMMAND_INSPECT_TRUNCATED.translationKey, report.omittedSlots)
        val targets = report.objects.filter { it.blacklistTarget }
        val modIds = targets.mapNotNull { it.confirmedModId }.distinct().sorted()
        if (modIds.isNotEmpty()) {
            sender.reply(RuleMessageKey.COMMAND_INSPECT_CONFIG.translationKey, "compat.inventoryStackLimitBlacklist.modIds", configList("modIds", modIds))
        }
        sender.reply(RuleMessageKey.COMMAND_INSPECT_WARNING.translationKey)
    }

    private fun configList(key: String, values: List<String>): String = "S:$key <\n${values.joinToString("\n")}\n>"

    /**
     * `/stackupup cache`：临时调试覆盖，只写内存中的已解析上限内容缓存。
     *
     * 语义只由参数个数决定（1 参=手持，2 参=item+limit(meta=0)，3 参=item+meta+limit），
     * 不从物品 ID 的冒号数量猜 meta。
     */
    private fun handleCacheCommand(sender: ICommandSender, args: Array<out String>) {
        if (!sender.canUseCommand(4, getName())) throw CommandException(RuleMessageKey.COMMAND_CACHE_PERMISSION.translationKey)
        val cacheArgs = args.drop(1)
        when (cacheArgs.getOrNull(0)) {
            CACHE_ACTION_SET -> handleCacheSet(sender, cacheArgs)
            CACHE_ACTION_CLEAR -> handleCacheClear(sender, cacheArgs)
            CACHE_ACTION_LIST -> {
                if (cacheArgs.size != 1) throw WrongUsageException(RuleMessageKey.COMMAND_CACHE_USAGE.translationKey)
                handleCacheList(sender)
            }
            else -> throw WrongUsageException(RuleMessageKey.COMMAND_CACHE_USAGE.translationKey)
        }
    }

    private fun handleCacheSet(sender: ICommandSender, cacheArgs: List<String>) {
        if (cacheArgs.size !in 2..4) throw WrongUsageException(RuleMessageKey.COMMAND_CACHE_USAGE.translationKey)
        val (item, meta) = cacheTarget(sender, cacheArgs.dropLast(1))
        val limit = parseCacheNumber(cacheArgs.last(), 1)
        val stored = StackLimitHooks.setResolvedItemLimit(item, meta, limit)
        sender.reply(RuleMessageKey.COMMAND_CACHE_SET_SUCCESS.translationKey, itemIdOf(item), meta, stored)
    }

    private fun handleCacheClear(sender: ICommandSender, cacheArgs: List<String>) {
        val (item, meta) = cacheTarget(sender, cacheArgs)
        val removed = StackLimitHooks.evictResolvedItemLimit(item, meta)
        sender.reply(
            if (removed) RuleMessageKey.COMMAND_CACHE_CLEAR_SUCCESS.translationKey else RuleMessageKey.COMMAND_CACHE_CLEAR_MISSING.translationKey,
            itemIdOf(item),
            meta,
        )
    }

    private fun handleCacheList(sender: ICommandSender) {
        val entries = StackLimitHooks.resolvedContentCacheEntries()
        sender.reply(RuleMessageKey.COMMAND_CACHE_LIST_HEADER.translationKey, entries.size)
        entries.forEach { entry ->
            sender.reply(RuleMessageKey.COMMAND_CACHE_LIST_ENTRY.translationKey, entry.itemId ?: "UNKNOWN", entry.meta, entry.value)
        }
    }

    /** set 去掉末尾 limit 后与 clear 共用同一套目标解析：1 参=手持，2 参=item(meta=0)，3 参=item+meta。 */
    private fun cacheTarget(sender: ICommandSender, cacheArgs: List<String>): Pair<Item, Int> = when (cacheArgs.size) {
        1 -> heldStack(sender).let { it.item to it.metadata }
        2 -> parseCacheItem(cacheArgs[1]) to 0
        3 -> parseCacheItem(cacheArgs[1]) to parseCacheNumber(cacheArgs[2], 0)
        else -> throw WrongUsageException(RuleMessageKey.COMMAND_CACHE_USAGE.translationKey)
    }

    private fun heldStack(sender: ICommandSender): ItemStack {
        val entity = sender.commandSenderEntity as? EntityLivingBase
            ?: throw CommandException(RuleMessageKey.COMMAND_CACHE_NO_HELD_ITEM.translationKey)
        val mainHand = entity.getHeldItem(EnumHand.MAIN_HAND)
        if (!mainHand.isEmpty) return mainHand
        val offHand = entity.getHeldItem(EnumHand.OFF_HAND)
        if (!offHand.isEmpty) return offHand
        throw CommandException(RuleMessageKey.COMMAND_CACHE_NO_HELD_ITEM.translationKey)
    }

    private fun parseCacheItem(value: String): Item =
        Item.getByNameOrId(value) ?: throw CommandException(RuleMessageKey.COMMAND_CACHE_INVALID_ITEM.translationKey, value)

    private fun parseCacheNumber(value: String, minimum: Int): Int {
        val parsed = value.toIntOrNull()
        if (parsed == null || parsed < minimum) throw CommandException(RuleMessageKey.COMMAND_CACHE_INVALID_NUMBER.translationKey, value)
        return parsed
    }

    private fun itemIdOf(item: Item): String = item.registryName?.toString() ?: "UNKNOWN"

    private fun handleStateCommand(sender: ICommandSender, args: Array<out String>) {
        when (args.getOrNull(1)) {
            STATE_ACTION_GET -> {
                val name = args.getOrNull(2) ?: throw WrongUsageException(getUsage(sender))
                val value = getState(name)
                sender.reply(
                    if (value) RuleMessageKey.COMMAND_STATE_GET.translationKey else RuleMessageKey.COMMAND_STATE_MISSING.translationKey,
                    name,
                    value,
                )
            }
            STATE_ACTION_SET -> {
                val name = args.getOrNull(2) ?: throw WrongUsageException(getUsage(sender))
                val value = parseStateBoolean(args.getOrNull(3) ?: throw WrongUsageException(getUsage(sender)))
                setState(name, value)
                sender.reply(RuleMessageKey.COMMAND_STATE_SET.translationKey, name, value)
            }
            else -> throw WrongUsageException(getUsage(sender))
        }
    }

    private fun parseStateBoolean(value: String): Boolean = when (value.lowercase()) {
        STATE_VALUE_TRUE, "1", "yes", "on" -> true
        STATE_VALUE_FALSE, "0", "no", "off" -> false
        else -> throw WrongUsageException(RuleMessageKey.COMMAND_USAGE.translationKey)
    }

    private fun emitReloadFeedback(sender: ICommandSender) {
        val report = StackUpUp.reload()
        sender.reply(RuleMessageKey.COMMAND_RELOAD_SUCCESS.translationKey)
        RuleFeedback.emitReloadErrors(report, sender::sendMessage)
        RuleFeedback.emitWarnings(report, sender::sendMessage)
    }

    private fun openRulesFile(sender: ICommandSender) {
        val file = RuleRuntimeCoordinator.getRulesFile()
        if (!file.exists()) {
            sender.reply(RuleMessageKey.COMMAND_EDIT_MISSING.translationKey, file.absolutePath)
            return
        }

        val desktop = openCapableDesktop()
        if (desktop == null) {
            sender.reply(RuleMessageKey.COMMAND_EDIT_UNSUPPORTED.translationKey)
            return
        }

        try {
            // 这里故意使用 OPEN，而不是 EDIT。
            // OPEN 会交给系统文件关联，尽量遵循用户自己的桌面默认行为，不强行指定编辑器。
            desktop.open(file)
            sender.reply(RuleMessageKey.COMMAND_EDIT_SUCCESS.translationKey, file.absolutePath)
        } catch (e: IOException) {
            sender.reply(RuleMessageKey.COMMAND_EDIT_FAILED.translationKey, e.message ?: "unknown")
        }
    }

    private fun openCapableDesktop(): Desktop? {
        if (!Desktop.isDesktopSupported()) {
            return null
        }

        val desktop = Desktop.getDesktop()
        return if (desktop.isSupported(Desktop.Action.OPEN)) desktop else null
    }

    private fun ICommandSender.reply(key: String, vararg args: Any) {
        sendMessage(TextComponentTranslation(key, *args))
    }

    private companion object {
        private const val SUBCOMMAND_RELOAD = "reload"
        private const val SUBCOMMAND_EDIT = "edit"
        private const val SUBCOMMAND_STATE = "state"
        private const val SUBCOMMAND_INSPECT = "inspect"
        private const val SUBCOMMAND_CACHE = "cache"
        private const val CACHE_ACTION_SET = "set"
        private const val CACHE_ACTION_CLEAR = "clear"
        private const val CACHE_ACTION_LIST = "list"
        private const val STATE_ACTION_GET = "get"
        private const val STATE_ACTION_SET = "set"
        private const val STATE_VALUE_TRUE = "true"
        private const val STATE_VALUE_FALSE = "false"
    }
}
