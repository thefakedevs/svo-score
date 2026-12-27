package ru.lavafrai.svogame.score.items

import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.CustomData
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import ru.lavafrai.svogame.score.Registration

class NetworkAssetIconItem(properties: Properties) : Item(properties) {
    companion object {
        const val ROOT_TAG = "SvoShopAssetIcon"
        const val ASSET_ID_TAG = "AssetId"
        const val IMAGE_URL_TAG = "ImageUrl"
        const val CACHE_TTL_SECONDS_TAG = "CacheTtlSeconds"
        const val FALLBACK_ITEM_TAG = "FallbackItem"
        const val DEFAULT_CACHE_TTL_SECONDS = 300

        fun createStack(
            assetId: String,
            imageUrl: String?,
            fallbackItemId: ResourceLocation,
            fallbackName: Component? = null,
            cacheTtlSeconds: Int = DEFAULT_CACHE_TTL_SECONDS,
        ): ItemStack {
            return ItemStack(Registration.ASSET_ICON_ITEM).apply {
                val iconTag = CompoundTag()
                iconTag.putString(ASSET_ID_TAG, assetId)
                imageUrl?.takeIf { it.isNotBlank() }?.let { iconTag.putString(IMAGE_URL_TAG, it) }
                iconTag.putInt(CACHE_TTL_SECONDS_TAG, cacheTtlSeconds.coerceAtLeast(10))
                iconTag.putString(FALLBACK_ITEM_TAG, fallbackItemId.toString())
                fallbackName?.let { set(DataComponents.CUSTOM_NAME, it) }
                set(DataComponents.CUSTOM_DATA, CustomData.of(CompoundTag().apply { put(ROOT_TAG, iconTag) }))
            }
        }

        fun iconTag(stack: ItemStack): CompoundTag? {
            val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag() ?: return null
            return if (tag.contains(ROOT_TAG, net.minecraft.nbt.Tag.TAG_COMPOUND.toInt())) {
                tag.getCompound(ROOT_TAG)
            } else {
                null
            }
        }
    }
}
