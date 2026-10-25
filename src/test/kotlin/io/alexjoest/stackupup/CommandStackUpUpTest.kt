package io.alexjoest.stackupup

import io.alexjoest.stackupup.diagnostic.InspectSelector
import io.alexjoest.stackupup.diagnostic.InventoryInspection
import io.alexjoest.stackupup.limit.RuleRuntime
import io.alexjoest.stackupup.rules.RuleField
import io.alexjoest.stackupup.rules.RuleMessageKey
import io.alexjoest.stackupup.rules.ast.FieldComparisonAst
import io.alexjoest.stackupup.rules.compile.RuleSnapshot
import io.alexjoest.stackupup.rules.io.RuleSourceLocator
import io.alexjoest.stackupup.rules.io.RuleStateService
import io.alexjoest.stackupup.rules.parse.DslParser
import net.minecraft.command.ICommandSender
import net.minecraft.command.WrongUsageException
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.init.Bootstrap
import net.minecraft.init.Items
import net.minecraft.inventory.EntityEquipmentSlot
import net.minecraft.item.ItemStack
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.profiler.Profiler
import net.minecraft.server.MinecraftServer
import net.minecraft.util.EnumHand
import net.minecraft.util.EnumHandSide
import net.minecraft.util.NonNullList
import net.minecraft.util.math.BlockPos
import net.minecraft.util.math.Vec3d
import net.minecraft.util.text.ITextComponent
import net.minecraft.util.text.TextComponentString
import net.minecraft.util.text.TextComponentTranslation
import net.minecraft.world.World
import net.minecraft.world.WorldProviderSurface
import net.minecraft.world.chunk.IChunkProvider
import net.minecraft.world.storage.WorldInfo
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class CommandStackUpUpTest {
    private lateinit var tempDir: File
    private lateinit var worldDir: File
    private lateinit var worldMarkdownFile: File
    private var previousMaxStackSize: Int = 0

    @BeforeEach
    fun setUp() {
        tempDir = createTempDirectory("stackupup-command").toFile()
        worldDir = File(tempDir, "world").apply { mkdirs() }
        worldMarkdownFile = File(File(File(worldDir, "data"), StackUpUpIds.MOD_ID), StackUpUpIds.WORLD_MARKDOWN_RULES_FILE_NAME)
        RuleSourceLocator.setWorldDirectoryForTests(worldDir)
        previousMaxStackSize = StackUpUpConfig.maxStackSize
        // 内容缓存是进程级静态表：换新快照 → 服务实例换新 → 首次访问按 epoch 整表清空。
        RuleRuntime.replaceSnapshot(RuleSnapshot(version = 0L, rules = emptyList()))
    }

    @AfterEach
    fun tearDown() {
        RuleSourceLocator.setWorldDirectoryForTests(null)
        tempDir.deleteRecursively()
        StackUpUpConfig.maxStackSize = previousMaxStackSize
        RuleRuntime.replaceSnapshot(RuleSnapshot(version = 0L, rules = emptyList()))
    }

    @Test
    fun commandMetadata_shouldUseStableIdsAndUsageKey() {
        val command = CommandStackUpUp()
        val sender = CapturingCommandSender()

        assertEquals(StackUpUpIds.MOD_ID, command.name)
        assertEquals(emptyList<String>(), command.aliases)
        assertEquals(RuleMessageKey.COMMAND_USAGE.translationKey, command.getUsage(sender))
    }

    @Test
    fun tabCompletions_shouldSuggestSubcommandsStateActionsAndBooleanTokens() {
        val command = CommandStackUpUp()

        assertEquals(listOf("reload"), command.completeArguments(arrayOf("r")))
        assertEquals(listOf("get", "set"), command.completeArguments(arrayOf("state", "")))
        assertEquals(listOf("false"), command.completeArguments(arrayOf("state", "set", "f")))
        assertEquals(listOf("slot", "block"), command.completeArguments(arrayOf("inspect", "")))
        assertEquals(listOf("none", "north"), command.completeArguments(arrayOf("inspect", "block", "0", "64", "0", "n")))
        assertEquals(emptyList<String>(), command.completeArguments(arrayOf("reload", "")))
        assertEquals(emptyList<String>(), command.completeArguments(arrayOf("state", "set", "false", "extra")))
    }

    @Test
    fun execute_shouldRejectMissingUnknownAndIncompleteStateUsage() {
        val command = command()
        val sender = CapturingCommandSender()

        assertWrongUsage(command, sender)
        assertWrongUsage(command, sender, "unknown")
        assertWrongUsage(command, sender, "state")
        assertWrongUsage(command, sender, "state", "get")
        assertWrongUsage(command, sender, "state", "set", "flag")
        assertWrongUsage(command, sender, "state", "set", "flag", "maybe")
        val inspectError = assertThrows(WrongUsageException::class.java) {
            command.executeArguments(sender, arrayOf("inspect", "block", "x", "1", "2", "none"))
        }
        assertEquals(RuleMessageKey.COMMAND_INSPECT_USAGE.translationKey, inspectError.message)
    }

    @Test
    fun inspectCommand_shouldUseRealInspectionAndRefuseInsufficientPermission() {
        val inventory = net.minecraft.inventory.InventoryBasic("inspect-test", false, 1)
        val container = object : net.minecraft.inventory.Container() {
            init {
                addSlotToContainer(net.minecraft.inventory.Slot(inventory, 0, 0, 0))
            }

            override fun canInteractWith(playerIn: net.minecraft.entity.player.EntityPlayer): Boolean = true
        }
        val report = InventoryInspection(emptyList()).inspectContainer(container, 0)
        val sender = CapturingCommandSender()
        val command = CommandStackUpUp(inspect = { _, selector ->
            assertEquals(InspectSelector.OpenContainer(), selector)
            report
        })

        command.executeArguments(sender, arrayOf("inspect"))

        assertEquals(RuleMessageKey.COMMAND_INSPECT_OBJECT.translationKey, (sender.messages[1] as TextComponentTranslation).key)
        assertTrue((sender.messages[1] as TextComponentTranslation).formatArgs[2].toString().startsWith(container.javaClass.name))
        assertEquals(4, command.requiredPermissionLevel)
        val denied = CapturingCommandSender(canUse = false)
        val exception = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(denied, arrayOf("inspect"))
        }
        assertEquals(RuleMessageKey.COMMAND_INSPECT_PERMISSION.translationKey, exception.message)
        assertEquals(0, denied.messages.size)
    }

    @Test
    fun executeStateSet_shouldParseTrueBooleanTokensAndReportStateSet() {
        writeWorldMarkdownState("feature" to false)
        val command = command()
        val sender = CapturingCommandSender()

        command.executeArguments(sender, arrayOf("state", "set", "feature", "yes"))

        assertWorldMarkdownContains("- feature = true")
        sender.assertLastTranslation(RuleMessageKey.COMMAND_STATE_SET.translationKey, "feature", true)
    }

    @Test
    fun executeStateSet_shouldParseFalseBooleanTokensAndKeepCurrentFalseBehavior() {
        writeWorldMarkdownState("feature" to true)
        val command = command()
        val sender = CapturingCommandSender()

        command.executeArguments(sender, arrayOf("state", "set", "feature", "off"))

        assertWorldMarkdownContains("- feature = false")
        sender.assertLastTranslation(RuleMessageKey.COMMAND_STATE_SET.translationKey, "feature", false)
    }

    private fun assertWrongUsage(command: CommandStackUpUp, sender: ICommandSender, vararg args: String) {
        val exception = assertThrows(WrongUsageException::class.java) {
            command.executeArguments(sender, args)
        }
        assertEquals(RuleMessageKey.COMMAND_USAGE.translationKey, exception.message)
    }

    @Test
    fun cacheSet_heldFormShouldWriteEntryForHeldItemMetadata() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender(heldEntity = HandsEntity().apply { setHeldItem(EnumHand.MAIN_HAND, ItemStack(Items.EGG, 1, 3)) })

        command.executeArguments(sender, arrayOf("cache", "set", "256"))

        assertEquals(
            listOf(StackLimitHooks.ContentCacheEntry(Items.EGG, 3, 256)),
            StackLimitHooks.resolvedContentCacheEntries(),
        )
        sender.assertLastTranslation(RuleMessageKey.COMMAND_CACHE_SET_SUCCESS.translationKey, "minecraft:egg", 3, 256)
    }

    @Test
    fun cacheSet_heldFormShouldFallBackToOffHandWhenMainHandIsEmpty() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender(heldEntity = HandsEntity().apply { setHeldItem(EnumHand.OFF_HAND, ItemStack(Items.EGG, 1, 0)) })

        command.executeArguments(sender, arrayOf("cache", "set", "128"))

        assertEquals(
            listOf(StackLimitHooks.ContentCacheEntry(Items.EGG, 0, 128)),
            StackLimitHooks.resolvedContentCacheEntries(),
        )
    }

    @Test
    fun cacheSet_explicitItemAndMetaShouldWriteThatKeyOnly() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()

        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", 0.toString(), "300"))

        assertEquals(
            listOf(StackLimitHooks.ContentCacheEntry(Items.EGG, 0, 300)),
            StackLimitHooks.resolvedContentCacheEntries(),
        )
        sender.assertLastTranslation(RuleMessageKey.COMMAND_CACHE_SET_SUCCESS.translationKey, "minecraft:egg", 0, 300)

        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "5", "400"))

        assertEquals(
            listOf(
                StackLimitHooks.ContentCacheEntry(Items.EGG, 0, 300),
                StackLimitHooks.ContentCacheEntry(Items.EGG, 5, 400),
            ),
            StackLimitHooks.resolvedContentCacheEntries(),
        )
    }

    @Test
    fun cacheSet_explicitItemOnlyShouldDefaultMetaToZero() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()

        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "192"))

        assertEquals(
            listOf(StackLimitHooks.ContentCacheEntry(Items.EGG, 0, 192)),
            StackLimitHooks.resolvedContentCacheEntries(),
        )
    }

    @Test
    fun cacheClear_shouldRemoveEntryAndReportMissingOnSecondCall() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()
        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "7", "256"))

        command.executeArguments(sender, arrayOf("cache", "clear", "minecraft:egg", "7"))

        assertTrue(StackLimitHooks.resolvedContentCacheEntries().isEmpty())
        sender.assertLastTranslation(RuleMessageKey.COMMAND_CACHE_CLEAR_SUCCESS.translationKey, "minecraft:egg", 7)

        command.executeArguments(sender, arrayOf("cache", "clear", "minecraft:egg", "7"))

        sender.assertLastTranslation(RuleMessageKey.COMMAND_CACHE_CLEAR_MISSING.translationKey, "minecraft:egg", 7)
    }

    @Test
    fun cacheClear_heldFormShouldUseHeldItemMetadata() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender(heldEntity = HandsEntity().apply { setHeldItem(EnumHand.MAIN_HAND, ItemStack(Items.EGG, 1, 4)) })
        StackLimitHooks.setResolvedItemLimit(Items.EGG, 4, 256)

        command.executeArguments(sender, arrayOf("cache", "clear"))

        assertTrue(StackLimitHooks.resolvedContentCacheEntries().isEmpty())
        sender.assertLastTranslation(RuleMessageKey.COMMAND_CACHE_CLEAR_SUCCESS.translationKey, "minecraft:egg", 4)
    }

    @Test
    fun cacheList_shouldReportHeaderAndEveryEntry() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()
        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "4", "256"))
        command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "0", "128"))
        sender.messages.clear()

        command.executeArguments(sender, arrayOf("cache", "list"))

        assertEquals(3, sender.messages.size)
        sender.assertTranslationAt(0, RuleMessageKey.COMMAND_CACHE_LIST_HEADER.translationKey, 2)
        sender.assertTranslationAt(1, RuleMessageKey.COMMAND_CACHE_LIST_ENTRY.translationKey, "minecraft:egg", 0, 128)
        sender.assertTranslationAt(2, RuleMessageKey.COMMAND_CACHE_LIST_ENTRY.translationKey, "minecraft:egg", 4, 256)
        assertRuleLine(sender.renderedAt(1), "minecraft:egg@0", 128)
        assertRuleLine(sender.renderedAt(2), "minecraft:egg@4", 256)
    }

    /**
     * 条目渲染结果必须就是一条 `.su` 规则行：带 `item = ` 前缀、meta 一律显式写出（含 0），
     * 且能被规则解析器原样读回。只比对键与参数无法证明“可复制成规则”，所以这里同时校验文本与解析结果。
     */
    private fun assertRuleLine(rendered: String, itemLiteral: String, value: Int) {
        assertEquals("item = $itemLiteral -> $value", rendered)
        val rule = DslParser.parseLine(rendered)
        val condition = rule.condition as FieldComparisonAst
        assertEquals(RuleField.ITEM, condition.field)
        assertEquals(itemLiteral, condition.literal)
        assertEquals(listOf(value), rule.action.steps.map { it.value })
    }

    @Test
    fun cacheSet_shouldRejectUnknownItemAndWriteNothing() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()

        val exception = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(sender, arrayOf("cache", "set", "stackupup_test:no_such_item", "256"))
        }

        assertEquals(RuleMessageKey.COMMAND_CACHE_INVALID_ITEM.translationKey, exception.message)
        assertTrue(StackLimitHooks.resolvedContentCacheEntries().isEmpty())
        assertTrue(sender.messages.isEmpty())
    }

    @Test
    fun cacheSet_shouldRejectNonPositiveLimitAndNegativeMeta() {
        Bootstrap.register()
        StackUpUpConfig.maxStackSize = 1000
        val command = command()
        val sender = CapturingCommandSender()

        val zeroLimit = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "0"))
        }
        assertEquals(RuleMessageKey.COMMAND_CACHE_INVALID_NUMBER.translationKey, zeroLimit.message)

        val negativeMeta = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "-1", "256"))
        }
        assertEquals(RuleMessageKey.COMMAND_CACHE_INVALID_NUMBER.translationKey, negativeMeta.message)

        val notANumber = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(sender, arrayOf("cache", "set", "minecraft:egg", "many"))
        }
        assertEquals(RuleMessageKey.COMMAND_CACHE_INVALID_NUMBER.translationKey, notANumber.message)

        assertTrue(StackLimitHooks.resolvedContentCacheEntries().isEmpty())
    }

    @Test
    fun cacheSet_heldFormShouldFailFastWithoutHeldItem() {
        Bootstrap.register()
        val command = command()
        val sender = CapturingCommandSender()

        val exception = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(sender, arrayOf("cache", "set", "256"))
        }

        assertEquals(RuleMessageKey.COMMAND_CACHE_NO_HELD_ITEM.translationKey, exception.message)
    }

    @Test
    fun cacheCommand_shouldRefuseInsufficientPermissionAndBadUsage() {
        Bootstrap.register()
        val command = command()
        val denied = CapturingCommandSender(canUse = false)
        val exception = assertThrows(net.minecraft.command.CommandException::class.java) {
            command.executeArguments(denied, arrayOf("cache", "list"))
        }
        assertEquals(RuleMessageKey.COMMAND_CACHE_PERMISSION.translationKey, exception.message)
        assertTrue(denied.messages.isEmpty())

        val sender = CapturingCommandSender()
        for (args in listOf(
            arrayOf("cache"),
            arrayOf("cache", "set"),
            arrayOf("cache", "list", "extra"),
            arrayOf("cache", "set", "minecraft:egg", "0", "1", "extra"),
            arrayOf("cache", "unknown"),
        )) {
            val usage = assertThrows(WrongUsageException::class.java) { command.executeArguments(sender, args) }
            assertEquals(RuleMessageKey.COMMAND_CACHE_USAGE.translationKey, usage.message)
        }
    }

    @Test
    fun cacheTabCompletions_shouldSuggestActionsAndStayEmptyForItemPosition() {
        val command = CommandStackUpUp()

        assertEquals(listOf("set", "clear", "list"), command.completeArguments(arrayOf("cache", "")))
        assertEquals(listOf("clear"), command.completeArguments(arrayOf("cache", "cle")))
        // clear 的 item 位置不补全：手持形式没有可提议的词，物品名也不在此处穷举。
        assertEquals(emptyList<String>(), command.completeArguments(arrayOf("cache", "clear", "")))
        assertEquals(emptyList<String>(), command.completeArguments(arrayOf("cache", "list", "")))
    }

    private fun command(): CommandStackUpUp {
        val service = RuleStateService { worldMarkdownFile }
        return CommandStackUpUp(
            getState = { name -> service.getState(name) ?: false },
            setState = service::setState,
        )
    }

    private fun writeWorldMarkdownState(vararg states: Pair<String, Boolean>) {
        worldMarkdownFile.parentFile.mkdirs()
        val stateLines = states.joinToString(System.lineSeparator()) { (name, value) -> "- $name = $value" }
        worldMarkdownFile.writeText(
            """
            # state
            $stateLines

            # rules
            item = minecraft:egg -> 64
            """.trimIndent() + System.lineSeparator(),
            Charsets.UTF_8,
        )
    }

    private fun assertWorldMarkdownContains(text: String) {
        val content = worldMarkdownFile.readText(Charsets.UTF_8)
        kotlin.test.assertTrue(content.contains(text), "Expected world markdown to contain '$text' but was:\n$content")
    }

    private class CapturingCommandSender(private val canUse: Boolean = true, private val heldEntity: Entity? = null) : ICommandSender {
        val messages = mutableListOf<ITextComponent>()

        override fun getName(): String = "test"

        override fun getDisplayName(): ITextComponent = TextComponentString(name)

        override fun sendMessage(component: ITextComponent) {
            messages.add(component)
        }

        override fun canUseCommand(permLevel: Int, commandName: String): Boolean = canUse

        override fun getPosition(): BlockPos = BlockPos.ORIGIN

        override fun getPositionVector(): Vec3d = Vec3d.ZERO

        override fun getEntityWorld(): World = throw UnsupportedOperationException("World is unused by these command tests")

        override fun getCommandSenderEntity(): Entity? = heldEntity

        override fun sendCommandFeedback(): Boolean = true

        override fun getServer(): MinecraftServer? = null

        fun assertLastTranslation(key: String, vararg args: Any) {
            assertTranslationAt(messages.lastIndex, key, *args)
        }

        fun assertTranslationAt(index: Int, key: String, vararg args: Any) {
            val message = messages[index] as TextComponentTranslation
            assertEquals(key, message.key)
            assertArrayEquals(args, message.formatArgs)
        }

        /** 用自有译表渲染第 [index] 条消息，断言玩家实际看到的文本而不是键与参数形状。 */
        fun renderedAt(index: Int): String {
            val message = messages[index] as TextComponentTranslation
            return LocalizedMessages.format(message.key, *message.formatArgs)
        }
    }

    /** 最小手持实体 stub：只实现主手/副手槽位读写，命令层用不到世界。 */
    private class HandsEntity : EntityLivingBase(CacheTestWorld()) {
        private val hands = NonNullList.withSize(2, ItemStack.EMPTY)
        private val armor = NonNullList.withSize(4, ItemStack.EMPTY)

        override fun getArmorInventoryList(): Iterable<ItemStack> = armor

        override fun getItemStackFromSlot(slotIn: EntityEquipmentSlot): ItemStack =
            if (slotIn.slotType == EntityEquipmentSlot.Type.ARMOR) armor[slotIn.index] else hands[slotIn.index]

        override fun setItemStackToSlot(slotIn: EntityEquipmentSlot, stack: ItemStack) {
            if (slotIn.slotType == EntityEquipmentSlot.Type.ARMOR) {
                armor[slotIn.index] = stack
            } else {
                hands[slotIn.index] = stack
            }
        }

        override fun getPrimaryHand(): EnumHandSide = EnumHandSide.RIGHT

        override fun readEntityFromNBT(compound: NBTTagCompound) = Unit

        override fun writeEntityToNBT(compound: NBTTagCompound) = Unit
    }

    private class CacheTestWorld : World(null, WorldInfo(NBTTagCompound()), WorldProviderSurface(), Profiler(), false) {
        override fun createChunkProvider(): IChunkProvider? = null

        override fun isChunkLoaded(x: Int, z: Int, allowEmpty: Boolean): Boolean = false
    }
}
