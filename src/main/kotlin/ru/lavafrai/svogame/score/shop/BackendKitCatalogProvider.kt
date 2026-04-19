package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.economy.ShopProduct
import ru.lavafrai.svogame.score.economy.ShopProductDisplay
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.economy.ShopTabPlacement
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem

object BackendKitCatalogProvider : SvoShopCatalogProvider {
    private val logger = LogUtils.getLogger()

    override suspend fun getTabs(player: ServerPlayer): List<ShopTab> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return emptyList()
        }

        val result = BackendInventoryService.getKitStackables(player)
        if (result.isFailure) {
            logger.warn("Failed to load backend kit inventory for player '{}' ({})", player.scoreboardName, player.uuid, result.exceptionOrNull())
            return emptyList()
        }

        val stacks = result.getOrThrow()
        if (stacks.isEmpty()) {
            return emptyList()
        }

        val fallbackItemId = itemId(settings.kitsDisplayItem, Items.CHEST)
        val products = stacks.map { stack ->
            val icon = NetworkAssetIconItem.createStack(
                assetId = stack.assetDefinitionId,
                imageUrl = stack.imageUrl,
                fallbackItemId = fallbackItemId,
                fallbackName = Component.literal(stack.displayName),
                cacheTtlSeconds = settings.assetImageRefreshIntervalSeconds,
            )
            icon.setHoverName(Component.literal(stack.displayName))
            val description = buildList {
                stack.description?.takeIf { it.isNotBlank() }?.let { add(Component.literal(it).withStyle(ChatFormatting.GRAY)) }
                add(Component.translatable("gui.svoshop.shop.backend_kit.asset", stack.assetKey).withStyle(ChatFormatting.DARK_GRAY))
                add(Component.translatable("gui.svoshop.shop.backend_kit.available", stack.amount).withStyle(ChatFormatting.GREEN))
            }
            applyLore(
                icon,
                description,
            )
            ShopProduct.BackendKitProduct(
                id = "backend-kit:${stack.assetKey}",
                kitId = stack.assetKey,
                backendUserId = BackendInventoryService.userId(player),
                remainingAmount = stack.amount,
                display = ShopProductDisplay(
                    icon = icon,
                    title = Component.literal(stack.displayName),
                    description = description,
                    countText = stack.amount.toString(),
                ),
            )
        }

        return listOf(
            ShopTab(
                id = "backend_kits",
                icon = itemStack(settings.kitsTabIcon, Items.ENDER_CHEST),
                name = Component.literal(settings.kitsTabName),
                filters = emptyList(),
                products = products,
                placement = ShopTabPlacement.RIGHT,
            )
        )
    }

    private fun itemStack(itemId: String, fallback: Item): ItemStack {
        val item = ForgeRegistries.ITEMS.getValue(itemId(itemId, fallback)) ?: fallback
        return ItemStack(item)
    }

    private fun itemId(itemId: String, fallback: Item): ResourceLocation {
        return runCatching { ResourceLocation(itemId) }.getOrNull()
            ?.takeIf { ForgeRegistries.ITEMS.containsKey(it) }
            ?: ForgeRegistries.ITEMS.getKey(fallback)
            ?: ResourceLocation("minecraft", "chest")
    }

    private fun applyLore(stack: ItemStack, lines: List<Component>) {
        val displayTag = stack.orCreateTag.getCompound("display").also {
            stack.orCreateTag.put("display", it)
        }
        val loreTag = ListTag()
        lines.forEach { line ->
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(line)))
        }
        displayTag.put("Lore", loreTag)
    }
}
