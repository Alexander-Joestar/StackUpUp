package io.alexjoest.stackupup.limit

import net.minecraft.item.ItemStack
import net.minecraft.util.ResourceLocation
import net.minecraftforge.fml.common.Loader
import java.lang.reflect.Field
import java.lang.reflect.Method

internal data class ResolvedGregTechMaterial(val name: String = "", val properties: Set<String> = emptySet(), val flags: Set<String> = emptySet())

object GregTechMaterialResolver {
    private const val GREGTECH_MOD_ID = "gregtech"
    private const val ORE_DICT_UNIFIER_CLASS_NAME = "gregtech.api.unification.OreDictUnifier"
    private const val META_ITEM_CLASS_NAME = "gregtech.api.items.metaitem.MetaItem"
    private const val MATERIAL_CLASS_NAME = "gregtech.api.unification.material.Material"
    private const val MATERIAL_PROPERTIES_CLASS_NAME = "gregtech.api.unification.material.properties.MaterialProperties"
    private const val MATERIAL_FLAGS_CLASS_NAME = "gregtech.api.unification.material.info.MaterialFlags"

    @Volatile
    private var handles: ReflectionHandles? = null

    @Volatile
    private var reflectionUnavailable = false

    @Volatile
    private var resolverOverride: ((ItemStack) -> String)? = null

    @Volatile
    private var contextResolverOverride: ((ItemStack) -> ResolvedGregTechMaterial)? = null

    @JvmStatic
    fun resolveMaterial(stack: ItemStack): String {
        resolverOverride?.let { return it(stack) }
        return resolveMaterial(stack, isGregTechLoaded())
    }

    internal fun resolve(stack: ItemStack): ResolvedGregTechMaterial {
        contextResolverOverride?.let { return it(stack) }
        resolverOverride?.let { return ResolvedGregTechMaterial(name = it(stack)) }
        if (stack.isEmpty || !isGregTechLoaded() || reflectionUnavailable) {
            return ResolvedGregTechMaterial()
        }
        return handles?.resolveContext(stack) ?: initializeHandles()?.resolveContext(stack) ?: ResolvedGregTechMaterial()
    }

    private fun resolveMaterial(stack: ItemStack, gregTechLoaded: Boolean): String {
        if (stack.isEmpty || !gregTechLoaded || reflectionUnavailable) {
            return ""
        }

        val currentHandles = handles ?: initializeHandles() ?: return ""
        return currentHandles.resolve(stack)
    }

    private fun isGregTechLoaded(): Boolean = runCatching { Loader.isModLoaded(GREGTECH_MOD_ID) }.getOrDefault(false)

    @Synchronized
    private fun initializeHandles(): ReflectionHandles? {
        handles?.let { return it }
        if (reflectionUnavailable) {
            return null
        }

        val primary = PrimaryHandles.create()
        val fallback = FallbackHandles.create()
        if (primary == null && fallback == null) {
            reflectionUnavailable = true
            return null
        }

        return ReflectionHandles(primary, fallback, MaterialAccess.create()).also { handles = it }
    }

    internal fun installResolverForTesting(resolver: (ItemStack) -> String): () -> Unit {
        val previous = resolverOverride
        resolverOverride = resolver
        return { resolverOverride = previous }
    }

    internal fun installContextResolverForTesting(resolver: (ItemStack) -> ResolvedGregTechMaterial): () -> Unit {
        val previous = contextResolverOverride
        contextResolverOverride = resolver
        return { contextResolverOverride = previous }
    }

    internal fun resetResolverForTesting() {
        resolverOverride = null
        contextResolverOverride = null
    }

    internal fun resolveMaterialForTesting(stack: ItemStack, gregTechLoaded: Boolean): String = resolveMaterial(stack, gregTechLoaded)

    internal fun resolveContextForTesting(stack: ItemStack, gregTechLoaded: Boolean): ResolvedGregTechMaterial =
        if (!gregTechLoaded) ResolvedGregTechMaterial() else resolve(stack)

    @Synchronized
    internal fun resetReflectionForTesting() {
        handles = null
        reflectionUnavailable = false
    }

    internal fun materialNameForTesting(material: Any): String = materialName(material)

    private data class ReflectionHandles(
        private val primary: PrimaryHandles?,
        private val fallback: FallbackHandles?,
        private val materialAccess: MaterialAccess?,
    ) {
        fun resolve(stack: ItemStack): String = primary?.resolve(stack).orEmpty().ifEmpty { fallback?.resolve(stack).orEmpty() }

        fun resolveContext(stack: ItemStack): ResolvedGregTechMaterial {
            val resolved = primary?.material(stack) ?: fallback?.material(stack) ?: return ResolvedGregTechMaterial()
            val details = materialAccess?.resolve(resolved) ?: ResolvedGregTechMaterial()
            return details.copy(name = materialName(resolved))
        }
    }

    private data class PrimaryHandles(private val getMaterial: Method) {
        fun resolve(stack: ItemStack): String = runCatching { resolveMaterialStack(getMaterial.invoke(null, stack)) }.getOrDefault("")

        fun material(stack: ItemStack): Any? = runCatching {
            getMaterial.invoke(null, stack)?.let { materialObject(it) }
        }.getOrNull()

        companion object {
            fun create(): PrimaryHandles? = runCatching {
                PrimaryHandles(Class.forName(ORE_DICT_UNIFIER_CLASS_NAME).getMethod("getMaterial", ItemStack::class.java))
            }.getOrNull()
        }
    }

    private data class FallbackHandles(private val metaItemClass: Class<*>, private val getItem: Method) {
        fun resolve(stack: ItemStack): String = runCatching {
            val item = stack.item
            if (!metaItemClass.isInstance(item)) return@runCatching ""
            val valueItem = getItem.invoke(item, stack) ?: return@runCatching ""
            materialNameFromValueItem(valueItem)
        }.getOrDefault("")

        fun material(stack: ItemStack): Any? = runCatching {
            val item = stack.item
            if (!metaItemClass.isInstance(item)) return@runCatching null
            getItem.invoke(item, stack)?.let(::materialObject)
        }.getOrNull()

        companion object {
            fun create(): FallbackHandles? = runCatching {
                val metaItemClass = Class.forName(META_ITEM_CLASS_NAME)
                FallbackHandles(metaItemClass, metaItemClass.getMethod("getItem", ItemStack::class.java))
            }.getOrNull()
        }
    }

    private data class MaterialAccess(
        private val getProperties: Method,
        private val materialProperties: Field,
        private val materialFlags: Field,
        private val flagValues: Field,
    ) {
        fun resolve(material: Any): ResolvedGregTechMaterial {
            val properties = runCatching {
                val values = materialProperties.get(getProperties.invoke(material)) as Map<*, *>
                values.keys.mapNotNullTo(sortedSetOf()) { it?.toString()?.takeIf(String::isNotBlank) }
            }.getOrDefault(emptySet())
            val flags = runCatching {
                val values = flagValues.get(materialFlags.get(material)) as? Iterable<*> ?: emptyList<Any>()
                values.mapNotNullTo(sortedSetOf()) { it?.toString()?.takeIf(String::isNotBlank) }
            }.getOrDefault(emptySet())
            return ResolvedGregTechMaterial(properties = properties, flags = flags)
        }

        companion object {
            fun create(): MaterialAccess? = runCatching {
                val materialClass = Class.forName(MATERIAL_CLASS_NAME)
                val propertiesClass = Class.forName(MATERIAL_PROPERTIES_CLASS_NAME)
                val flagsClass = Class.forName(MATERIAL_FLAGS_CLASS_NAME)
                MaterialAccess(
                    getProperties = materialClass.getMethod("getProperties"),
                    materialProperties = propertiesClass.getDeclaredField("propertyMap").accessibleField(),
                    materialFlags = materialClass.getDeclaredField("flags").accessibleField(),
                    flagValues = flagsClass.getDeclaredField("flags").accessibleField(),
                )
            }.getOrNull()
        }
    }

    private fun Field.accessibleField(): Field = apply { isAccessible = true }

    private fun materialNameFromValueItem(valueItem: Any): String = materialObject(valueItem)?.let(::materialName).orEmpty()

    private fun materialObject(valueItem: Any): Any? = methodResult(valueItem, "getMaterial")

    private fun resolveMaterialStack(materialStack: Any?): String {
        if (materialStack == null) return ""
        return materialObject(materialStack)?.let(::materialName).orEmpty()
    }

    private fun materialName(material: Any): String = methodResult(material, "getRegistryName")?.toRegistryMaterialId()
        ?: stringMethod(material, "getName")
        ?: ""

    private fun Any.toRegistryMaterialId(): String? = when (this) {
        is ResourceLocation -> toString()
        is String -> takeIf { it.isRegistryLikeId() }
        else -> takeIf { it.javaClass.name.contains("ResourceLocation") }
            ?.toString()
            ?.takeIf { it.isRegistryLikeId() }
    }

    private fun String.isRegistryLikeId(): Boolean = matches(Regex("[a-z0-9_.-]+:[a-z0-9_./-]+"))

    private fun stringMethod(target: Any, name: String): String? = (methodResult(target, name) as? String)?.takeUnless { it.isBlank() }

    private fun methodResult(target: Any, name: String): Any? = runCatching { target.javaClass.getMethod(name).invoke(target) }.getOrNull()
}
