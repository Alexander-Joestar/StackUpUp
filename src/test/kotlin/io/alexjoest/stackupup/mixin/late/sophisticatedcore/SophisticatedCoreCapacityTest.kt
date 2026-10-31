package io.alexjoest.stackupup.mixin.late.sophisticatedcore

import io.alexjoest.stackupup.bootstrap.StackUpUpMixinConnector
import io.alexjoest.stackupup.compat.sophisticatedcore.SophisticatedCoreCapacity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Paths

class SophisticatedCoreCapacityTest {
    @Test
    fun baseStackLimitUsesTheItemLimitAndNativeUpgradeMultiplier() {
        assertEquals(
            256,
            SophisticatedCoreCapacity.resolveBaseStackLimit(64, 256, 64, 1, 10_000, true),
        )
        assertEquals(
            768,
            SophisticatedCoreCapacity.resolveBaseStackLimit(128, 256, 192, 3, 10_000, true),
        )
    }

    @Test
    fun baseStackLimitPreservesNonStackableAndDowngradeLimits() {
        assertEquals(
            256,
            SophisticatedCoreCapacity.resolveBaseStackLimit(256, 256, 192, 3, 10_000, false),
        )
        assertEquals(
            128,
            SophisticatedCoreCapacity.resolveBaseStackLimit(128, 256, 32, 1, 10_000, true),
        )
        assertEquals(
            64,
            SophisticatedCoreCapacity.resolveBaseStackLimit(64, 256, 64, 1, 64, true),
        )
    }

    @Test
    fun slotLimitScalesTheNativeCapacityForOrdinarySlots() {
        assertEquals(10_000, SophisticatedCoreCapacity.resolveSlotLimit(64, 64, 10_000))
        assertEquals(30_000, SophisticatedCoreCapacity.resolveSlotLimit(192, 192, 10_000))
        assertEquals(32, SophisticatedCoreCapacity.resolveSlotLimit(32, 32, 10_000))
        assertEquals(64, SophisticatedCoreCapacity.resolveSlotLimit(64, 64, 64))
    }

    @Test
    fun cloneSimulationUsesCoreItemLimitOnlyForCoreInventories() {
        assertEquals(768, SophisticatedCoreCapacity.resolveCloneStackLimit(true, 10_000, 768))
        assertEquals(10_000, SophisticatedCoreCapacity.resolveCloneStackLimit(false, 10_000, 768))
    }

    @Test
    fun capacityConfigIsOptionalAndRegisteredOnlyForSophisticatedCore() {
        val configPath = Paths.get("src/main/resources", CAPACITY_CONFIG)
        assertTrue(Files.isRegularFile(configPath))
        val json = String(Files.readAllBytes(configPath), Charsets.UTF_8)

        assertEquals("false", jsonScalar(json, "required"))
        assertEquals(PACKAGE, jsonString(json, "package"))
        assertEquals(
            listOf("SophisticatedCoreInventoryHandlerMixin", "SophisticatedCoreInventoryHelperCloneMixin"),
            jsonStringArray(json, "mixins"),
        )

        val connector = StackUpUpMixinConnector()
        val module = connector.capacityModules.single { it.config == CAPACITY_CONFIG }
        assertEquals(MOD_ID, module.modId)
        assertFalse((connector.modules + connector.classicModules).any { it.config == CAPACITY_CONFIG })
        assertTrue(connector.shouldQueue(CAPACITY_CONFIG, { it == MOD_ID }, connector.capacityModules))
        assertFalse(connector.shouldQueue(CAPACITY_CONFIG, { false }, connector.capacityModules))
    }

    @Test
    fun capacityConfigRequiresBothSophisticatedCoreClasses() {
        val connector = StackUpUpMixinConnector()
        val classNames = setOf(
            "com.exiledradio.scorelegacy.inventory.InventoryHandler",
            "com.exiledradio.scorelegacy.util.InventoryHelper\$1",
        )
        val missingHandler = connector.shouldQueue(
            CAPACITY_CONFIG,
            { it == MOD_ID },
            connector.capacityModules,
            isClassPresent = { it != "com.exiledradio.scorelegacy.inventory.InventoryHandler" },
        )
        val missingClone = connector.shouldQueue(
            CAPACITY_CONFIG,
            { it == MOD_ID },
            connector.capacityModules,
            isClassPresent = { it != "com.exiledradio.scorelegacy.util.InventoryHelper\$1" },
        )
        val present = connector.shouldQueue(
            CAPACITY_CONFIG,
            { it == MOD_ID },
            connector.capacityModules,
            isClassPresent = { it in classNames },
        )

        assertFalse(missingHandler)
        assertFalse(missingClone)
        assertTrue(present)
    }

    private fun jsonString(json: String, key: String): String? = Regex("\\\"$key\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").find(json)?.groupValues?.get(1)

    private fun jsonScalar(json: String, key: String): String? = Regex("\\\"$key\\\"\\s*:\\s*([A-Za-z0-9_.-]+)").find(json)?.groupValues?.get(1)

    private fun jsonStringArray(json: String, key: String): List<String> = Regex("\\\"$key\\\"\\s*:\\s*\\[(.*?)]", RegexOption.DOT_MATCHES_ALL)
        .find(json)
        ?.groupValues
        ?.get(1)
        ?.let { body -> Regex("\\\"([^\\\"]+)\\\"").findAll(body).map { it.groupValues[1] }.toList() }
        .orEmpty()

    private companion object {
        const val CAPACITY_CONFIG = "mixins.stackupup.capacity.late.sophisticatedcore.json"
        const val MOD_ID = "scorelegacy"
        const val PACKAGE = "io.alexjoest.stackupup.mixin.late.sophisticatedcore"
    }
}
