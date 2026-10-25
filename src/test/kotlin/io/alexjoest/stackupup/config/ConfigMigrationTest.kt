package io.alexjoest.stackupup.config

import io.alexjoest.stackupup.config.ConfigMigrationAction.MoveProperty
import io.alexjoest.stackupup.config.ConfigMigrationAction.RemoveCategory
import io.alexjoest.stackupup.config.ConfigMigrationAction.RemoveProperty
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConfigMigrationTest {
    @Test
    fun `clean config produces no actions`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "general" to mapOf("maxStackSize" to "64000"),
                "compat.vanilla" to mapOf("craftingSlotLimit" to "128"),
            ),
        )

        assertTrue(ConfigMigration.planMigrations(view).isEmpty())
    }

    @Test
    fun `missing config produces no actions`() {
        assertTrue(ConfigMigration.planMigrations(FakeConfigFileView()).isEmpty())
    }

    @Test
    fun `stale general key moves to vanilla when target is absent`() {
        val view = FakeConfigFileView(
            keys = mapOf("general" to mapOf("craftingSlotLimit" to "640")),
        )

        assertEquals(
            listOf(MoveProperty("general", "craftingSlotLimit", "compat.vanilla", "640")),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `stale general key is removed when target already exists`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "general" to mapOf("craftingSlotLimit" to "640"),
                "compat.vanilla" to mapOf("craftingSlotLimit" to "128"),
            ),
        )

        assertEquals(
            listOf(RemoveProperty("general", "craftingSlotLimit", "640")),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `key lookup ignores case`() {
        val view = FakeConfigFileView(
            keys = mapOf("general" to mapOf("CraftingSlotLimit" to "640")),
        )

        assertEquals(
            listOf(MoveProperty("general", "CraftingSlotLimit", "compat.vanilla", "640")),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `both nuclearcraft upgrade limits are removed with the emptied category`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "compat.nuclearcraft" to mapOf(
                    "energyUpgradeLimit" to "64",
                    "speedUpgradeLimit" to "64",
                ),
            ),
        )

        assertEquals(
            listOf(
                RemoveProperty("compat.nuclearcraft", "energyUpgradeLimit", "64"),
                RemoveProperty("compat.nuclearcraft", "speedUpgradeLimit", "64"),
                RemoveCategory("compat.nuclearcraft"),
            ),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `nuclearcraft category survives while it still holds other keys`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "compat.nuclearcraft" to mapOf(
                    "energyUpgradeLimit" to "64",
                    "speedUpgradeLimit" to "64",
                    "somethingElse" to "1",
                ),
            ),
        )

        assertEquals(
            listOf(
                RemoveProperty("compat.nuclearcraft", "energyUpgradeLimit", "64"),
                RemoveProperty("compat.nuclearcraft", "speedUpgradeLimit", "64"),
            ),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `nuclearcraft category survives while it still has child categories`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "compat.nuclearcraft" to mapOf("energyUpgradeLimit" to "64"),
            ),
            children = mapOf("compat.nuclearcraft" to setOf("custom")),
        )

        assertEquals(
            listOf(RemoveProperty("compat.nuclearcraft", "energyUpgradeLimit", "64")),
            ConfigMigration.planMigrations(view),
        )
    }

    @Test
    fun `crafting slot limit and nuclearcraft migrations are planned together`() {
        val view = FakeConfigFileView(
            keys = mapOf(
                "general" to mapOf("craftingSlotLimit" to "640"),
                "compat.nuclearcraft" to mapOf(
                    "energyUpgradeLimit" to "64",
                    "speedUpgradeLimit" to "64",
                ),
            ),
        )

        assertEquals(
            listOf(
                MoveProperty("general", "craftingSlotLimit", "compat.vanilla", "640"),
                RemoveProperty("compat.nuclearcraft", "energyUpgradeLimit", "64"),
                RemoveProperty("compat.nuclearcraft", "speedUpgradeLimit", "64"),
                RemoveCategory("compat.nuclearcraft"),
            ),
            ConfigMigration.planMigrations(view),
        )
    }

    private class FakeConfigFileView(
        private val keys: Map<String, Map<String, String>> = emptyMap(),
        private val children: Map<String, Set<String>> = emptyMap(),
    ) : ConfigFileView {
        override fun keyNames(category: String): Set<String> = keys[category]?.keys ?: emptySet()

        override fun childCategoryNames(category: String): Set<String> = children[category] ?: emptySet()

        override fun value(category: String, key: String): String = requireNotNull(keys[category]?.get(key)) { "测试数据缺少 $category.$key 的值" }
    }
}
