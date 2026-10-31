package io.alexjoest.stackupup.bootstrap

import io.alexjoest.stackupup.core.InventoryStackLimitHook
import io.alexjoest.stackupup.core.resetInventoryExpansionForTesting
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

/**
 * Sophisticated Core 容量配置的 discovered source gate 行为断言。
 *
 * 场景来自 M55 结论：connector 执行时普通 mod jar 尚未进入 `LaunchClassLoader` sources，
 * 因此 gate 必须能在 `ModDiscoverer.getModSources("scorelegacy")` 返回的 jar/目录 source 上
 * 直接核对两个精确 `.class` 条目，并对空 source、缺条目与不可读 source 保持跳过。
 *
 * 全部夹具是 `@TempDir` 内的临时 jar/目录，不读取真实 mods 目录。
 */
class StackUpUpMixinConnectorDiscoveredSourceTest {
    @TempDir
    lateinit var temporaryDirectory: Path

    @BeforeEach
    fun resetExpansionState() {
        resetInventoryExpansionForTesting()
    }

    @AfterEach
    fun restoreExpansionState() {
        resetInventoryExpansionForTesting()
    }

    @Test
    fun jarSourceWithBothClassesLetsConnectorQueueCapacityConfig() {
        val jar = writeJar("SophisticatedCoreLegacy-1.1.0.jar", SOPHISTICATED_CORE_CLASS_ENTRIES)
        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()

        StackUpUpMixinConnector().connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { false },
            discoveredModSources = { modId -> if (modId == MOD_ID) setOf(jar) else emptySet() },
        ) { queued += it }

        assertTrue(
            queued.contains(CAPACITY_CONFIG),
            "已发现 source 同时包含两个目标类时 connector 必须入队该配置，实际: $queued",
        )
    }

    @Test
    fun jarSourceMissingEitherClassSkipsCapacityConfig() {
        val missingHandler = writeJar(
            "missing-handler.jar",
            SOPHISTICATED_CORE_CLASS_ENTRIES - "com/exiledradio/scorelegacy/inventory/InventoryHandler.class",
        )
        val missingClone = writeJar(
            "missing-clone.jar",
            SOPHISTICATED_CORE_CLASS_ENTRIES - "com/exiledradio/scorelegacy/util/InventoryHelper\$1.class",
        )

        listOf(missingHandler, missingClone).forEach { jar ->
            InventoryStackLimitHook.configureExpansionEnabled(true)
            val queued = mutableListOf<String>()
            StackUpUpMixinConnector().connectLate(
                conflicts = emptyList(),
                isModPresent = { true },
                isClassPresent = { false },
                discoveredModSources = { modId -> if (modId == MOD_ID) setOf(jar) else emptySet() },
            ) { queued += it }

            assertFalse(
                queued.contains(CAPACITY_CONFIG),
                "缺任一类时必须保持 fail-closed，jar=${jar.name}，实际: $queued",
            )
        }
    }

    @Test
    fun emptySourceSetSkipsCapacityConfig() {
        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()

        StackUpUpMixinConnector().connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { false },
            discoveredModSources = { emptySet() },
        ) { queued += it }

        assertFalse(queued.contains(CAPACITY_CONFIG), "空 source 集合必须跳过，实际: $queued")
    }

    @Test
    fun unreadableSourceSkipsCapacityConfig() {
        val unreadable = temporaryDirectory.resolve("corrupt.jar").toFile()
        unreadable.writeText("not a jar")

        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()
        StackUpUpMixinConnector().connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { false },
            discoveredModSources = { modId -> if (modId == MOD_ID) setOf(unreadable) else emptySet() },
        ) { queued += it }

        assertFalse(queued.contains(CAPACITY_CONFIG), "不可读 source 必须跳过，实际: $queued")
    }

    @Test
    fun directorySourceIsInspectedLikeJarSource() {
        val sourceRoot = temporaryDirectory.resolve("scorelegacy-classes").toFile()
        SOPHISTICATED_CORE_CLASS_ENTRIES.forEach { entry ->
            val target = File(sourceRoot, entry)
            target.parentFile.mkdirs()
            target.writeBytes(byteArrayOf(0))
        }

        val connector = StackUpUpMixinConnector()
        assertTrue(
            connector.isClassEntriesPresentInDiscoveredSources(MOD_ID, SOPHISTICATED_CORE_CLASSES) { setOf(sourceRoot) },
            "目录 source 命中两个类时必须通过",
        )

        assertFalse(
            connector.isClassEntriesPresentInDiscoveredSources(MOD_ID, SOPHISTICATED_CORE_CLASSES) {
                setOf(temporaryDirectory.resolve("absent-directory").toFile())
            },
            "目录 source 缺条目时必须 fail-closed",
        )
    }

    @Test
    fun anySingleSourceContainingBothClassesIsEnough() {
        val withoutClasses = writeJar("unrelated.jar", setOf("com/example/Other.class"))
        val withClasses = writeJar("scorelegacy.jar", SOPHISTICATED_CORE_CLASS_ENTRIES)

        assertTrue(
            StackUpUpMixinConnector().isClassEntriesPresentInDiscoveredSources(MOD_ID, SOPHISTICATED_CORE_CLASSES) {
                setOf(withoutClasses, withClasses)
            },
            "多个 source 中任一个同时包含两个类即应通过",
        )
        assertFalse(
            StackUpUpMixinConnector().isClassEntriesPresentInDiscoveredSources(MOD_ID, SOPHISTICATED_CORE_CLASSES) {
                setOf(withoutClasses)
            },
            "所有 source 都缺条目时必须 fail-closed",
        )
    }

    @Test
    fun classesSplitAcrossSourcesDoNotPassGate() {
        val handlerOnly = writeJar(
            "handler-only.jar",
            setOf("com/exiledradio/scorelegacy/inventory/InventoryHandler.class"),
        )
        val cloneOnly = writeJar(
            "clone-only.jar",
            setOf("com/exiledradio/scorelegacy/util/InventoryHelper\$1.class"),
        )

        assertFalse(
            StackUpUpMixinConnector().isClassEntriesPresentInDiscoveredSources(MOD_ID, SOPHISTICATED_CORE_CLASSES) {
                setOf(handlerOnly, cloneOnly)
            },
            "两个类分散在不同 source 中不构成同一次写入路径的证据",
        )
    }

    @Test
    fun classLoaderProbeStillShortCircuitsBeforeSourceInspection() {
        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()
        var sourceLookups = 0

        StackUpUpMixinConnector().connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { true },
            discoveredModSources = { modId ->
                if (modId == MOD_ID) sourceLookups++
                emptySet()
            },
        ) { queued += it }

        assertTrue(queued.contains(CAPACITY_CONFIG), "classloader 探测已命中时不应依赖 source 结果")
        assertEquals(0, sourceLookups, "classloader 探测命中后不得再读取 discovered source")
    }

    @Test
    fun nonSophisticatedCoreCapacityConfigsAreUnaffectedBySourceGate() {
        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()

        StackUpUpMixinConnector().connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { false },
            discoveredModSources = { emptySet() },
        ) { queued += it }

        val otherCapacityConfigs = StackUpUpMixinConnector().capacityModules
            .map { it.config }
            .filter { it != CAPACITY_CONFIG }
        assertTrue(
            queued.containsAll(otherCapacityConfigs),
            "其他 late 模组的探测不得受 Sophisticated Core source gate 影响，实际: $queued",
        )
        assertEquals(
            otherCapacityConfigs.size,
            queued.count { it in otherCapacityConfigs },
            "其他 capacity 配置必须各入队一次，实际: $queued",
        )
    }

    @Test
    fun productionSourceProbeIsWiredAndFailsClosedWithoutDiscovery() {
        val connector = StackUpUpMixinConnector()

        // 生产探针直接读取 ModDiscoverer.getModSources；测试 JVM 从未执行 ModDiscoverer.discover()，
        // 因此这里只要求探针本身不抛错并保持空集合语义，具体条目匹配由上面的注入测试覆盖。
        val sources = connector.discoveredModSourcesForConnector(MOD_ID)
        assertTrue(sources.isEmpty(), "未执行 mod discovery 时生产探针必须返回空集合，实际: $sources")

        InventoryStackLimitHook.configureExpansionEnabled(true)
        val queued = mutableListOf<String>()
        connector.connectLate(
            conflicts = emptyList(),
            isModPresent = { true },
            isClassPresent = { false },
        ) { queued += it }

        assertFalse(
            queued.contains(CAPACITY_CONFIG),
            "生产 source 探针无证据时必须跳过 Sophisticated Core 配置，实际: $queued",
        )
    }

    private fun writeJar(name: String, entries: Set<String>): File {
        val jar = temporaryDirectory.resolve(name).toFile()
        JarOutputStream(Files.newOutputStream(jar.toPath())).use { output ->
            entries.forEach { entry ->
                output.putNextEntry(JarEntry(entry))
                output.write(byteArrayOf(0))
                output.closeEntry()
            }
        }
        return jar
    }

    private companion object {
        private const val MOD_ID = "scorelegacy"
        private const val CAPACITY_CONFIG = "mixins.stackupup.capacity.late.sophisticatedcore.json"
        private val SOPHISTICATED_CORE_CLASSES = listOf(
            "com.exiledradio.scorelegacy.inventory.InventoryHandler",
            "com.exiledradio.scorelegacy.util.InventoryHelper\$1",
        )
        private val SOPHISTICATED_CORE_CLASS_ENTRIES = SOPHISTICATED_CORE_CLASSES
            .map { className -> className.replace('.', '/') + ".class" }
            .toSet()
    }
}
