package ru.lavafrai.svogame.score.items

import com.mojang.serialization.Dynamic
import net.minecraft.SharedConstants
import net.minecraft.core.component.DataComponentPatch
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.NbtOps
import net.minecraft.nbt.Tag
import net.minecraft.util.datafix.DataFixers
import net.minecraft.util.datafix.fixes.References
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.server.ServerLifecycleHooks

/** The catalog and kit files still use SNBT; new exports preserve the entire data component patch. */
object ShopItemData {
    private const val PATCH = "SvoShopComponents"
    private const val LEGACY_VERSION = 3465 // Minecraft 1.20.1

    private fun registryOps() = checkNotNull(ServerLifecycleHooks.getCurrentServer())
        .registryAccess().createSerializationContext(NbtOps.INSTANCE)

    fun export(stack: ItemStack): String? {
        if (stack.isComponentsPatchEmpty) return null
        val data = DataComponentPatch.CODEC.encodeStart(registryOps(), stack.componentsPatch).getOrThrow()
        return CompoundTag().apply { put(PATCH, data) }.toString()
    }

    fun apply(stack: ItemStack, tag: CompoundTag) {
        val data = if (tag.contains(PATCH, Tag.TAG_COMPOUND.toInt())) {
            tag.getCompound(PATCH)
        } else {
            // Vanilla moves display, enchantments and damage to typed components and retains
            // mod-specific tags (including TaCZ GunId, AmmoId, AttachmentId) as custom_data.
            val legacy: Tag = CompoundTag().apply {
                putString("id", BuiltInRegistries.ITEM.getKey(stack.item).toString())
                putByte("Count", 1)
                put("tag", tag)
            }
            val converted = DataFixers.getDataFixer().update(
                References.ITEM_STACK, Dynamic(NbtOps.INSTANCE, legacy),
                LEGACY_VERSION, SharedConstants.getCurrentVersion().dataVersion.version,
            ).value as CompoundTag
            converted.getCompound("components")
        }
        val components = DataComponentPatch.CODEC.parse(registryOps(), data).getOrThrow()
        stack.applyComponentsAndValidate(components)
    }
}
