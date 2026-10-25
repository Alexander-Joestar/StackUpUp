package io.alexjoest.stackupup.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

class InventoryClassHierarchyRepositoryTest {
    @Test
    fun successfulMetadata_shouldBeReadOnceAcrossTargetQueries() {
        val ancestorName = "fixture/Ancestor"
        val reads = mutableMapOf<String, Int>()
        val repository = countingRepository(
            mapOf(
                ancestorName to classBytes(ancestorName),
                "java/lang/Object" to classBytes("java/lang/Object", superName = null),
            ),
            reads,
        )
        val root = metadata("fixture/Child", superName = ancestorName)

        repeat(2) {
            assertFalse(repository.isStackLimitTarget(root))
        }

        assertEquals(1, reads[ancestorName])
    }

    @Test
    fun missingMetadata_shouldBeRetriedOnNextQuery() {
        val parentName = "fixture/LateInventoryParent"
        val parentBytes = classBytes(parentName, interfaces = arrayOf(INVENTORY_INTERFACE))
        var parentReads = 0
        val repository = InventoryClassHierarchyRepository(
            object : InventoryClassHierarchyRepository.MetadataSource {
                override fun read(internalName: String): ByteArray? {
                    if (internalName != parentName) {
                        return null
                    }
                    parentReads++
                    return if (parentReads == 1) null else parentBytes
                }
            },
        )
        val root = metadata("fixture/LateInventoryChild", superName = parentName)

        assertFalse(repository.implementsInventory(root))
        assertTrue(repository.implementsInventory(root))
        assertEquals(2, parentReads)
    }

    @Test
    fun inheritedInventoryTarget_shouldRemainRecognized() {
        assertInheritedTarget(INVENTORY_INTERFACE)
    }

    @Test
    fun inheritedItemHandlerTarget_shouldRemainRecognized() {
        assertInheritedTarget(ITEM_HANDLER_INTERFACE)
    }

    @Test
    fun inheritedSlotTarget_shouldRemainRecognized() {
        val parentName = "fixture/SlotParent"
        val reads = mutableMapOf<String, Int>()
        val repository = countingRepository(
            mapOf(parentName to classBytes(parentName, superName = SLOT_CLASS)),
            reads,
        )

        assertTrue(repository.isStackLimitTarget(metadata("fixture/SlotChild", superName = parentName)))
        assertEquals(1, reads[parentName])
    }

    private fun assertInheritedTarget(targetInterface: String) {
        val parentName = "fixture/Parent"
        val reads = mutableMapOf<String, Int>()
        val repository = countingRepository(
            mapOf(parentName to classBytes(parentName, interfaces = arrayOf(targetInterface))),
            reads,
        )

        assertTrue(repository.isStackLimitTarget(metadata("fixture/Child", superName = parentName)))
        assertEquals(1, reads[parentName])
    }

    private fun countingRepository(metadataByName: Map<String, ByteArray>, reads: MutableMap<String, Int>): InventoryClassHierarchyRepository =
        InventoryClassHierarchyRepository(
            object : InventoryClassHierarchyRepository.MetadataSource {
                override fun read(internalName: String): ByteArray? {
                    reads[internalName] = (reads[internalName] ?: 0) + 1
                    return metadataByName[internalName]
                }
            },
        )

    private fun metadata(name: String, superName: String? = "java/lang/Object", interfaces: Array<String> = emptyArray()) =
        InventoryClassHierarchyRepository.ClassMetadata(name, Opcodes.ACC_PUBLIC, superName, interfaces)

    private fun classBytes(name: String, superName: String? = "java/lang/Object", interfaces: Array<String> = emptyArray()): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V1_6, Opcodes.ACC_PUBLIC, name, null, superName, interfaces)
        writer.visitEnd()
        return writer.toByteArray()
    }

    private companion object {
        const val INVENTORY_INTERFACE = "net/minecraft/inventory/IInventory"
        const val ITEM_HANDLER_INTERFACE = "net/minecraftforge/items/IItemHandler"
        const val SLOT_CLASS = "net/minecraft/inventory/Slot"
    }
}
