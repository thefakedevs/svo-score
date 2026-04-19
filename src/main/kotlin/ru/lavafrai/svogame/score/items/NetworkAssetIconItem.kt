package ru.lavafrai.svogame.score.items

import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraftforge.client.extensions.common.IClientItemExtensions
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.score.client.AssetIconItemClientExtensions
import java.util.function.Consumer

class NetworkAssetIconItem(properties: Properties) : Item(properties) {
    override fun initializeClient(consumer: Consumer<IClientItemExtensions>) {
        consumer.accept(AssetIconItemClientExtensions)
    }

    companion object {
        const val ROOT_TAG = "SvoShopAssetIcon"
        const val ASSET_ID_TAG = "AssetId"
        const val IMAGE_URL_TAG = "ImageUrl"
        const val CACHE_TTL_SECONDS_TAG = "CacheTtlSeconds"
        const val FALLBACK_ITEM_TAG = "FallbackItem"
        const val FALLBACK_NAME_TAG = "FallbackName"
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
                fallbackName?.let { iconTag.putString(FALLBACK_NAME_TAG, Component.Serializer.toJson(it)) }
                orCreateTag.put(ROOT_TAG, iconTag)
            }
        }

        fun iconTag(stack: ItemStack): CompoundTag? {
            val tag = stack.tag ?: return null
            return if (tag.contains(ROOT_TAG, net.minecraft.nbt.Tag.TAG_COMPOUND.toInt())) {
                tag.getCompound(ROOT_TAG)
            } else {
                null
            }
        }
    }
}
