package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.ItemLore
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import net.minecraft.core.registries.BuiltInRegistries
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
            icon.set(DataComponents.CUSTOM_NAME, Component.literal(stack.displayName))
            icon.set(DataComponents.HIDE_ADDITIONAL_TOOLTIP, net.minecraft.util.Unit.INSTANCE)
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
        val item = BuiltInRegistries.ITEM.getOptional(itemId(itemId, fallback)).orElse(null) ?: fallback
        return ItemStack(item)
    }

    private fun itemId(itemId: String, fallback: Item): ResourceLocation {
        return runCatching { ResourceLocation.parse(itemId) }.getOrNull()
            ?.takeIf { BuiltInRegistries.ITEM.containsKey(it) }
            ?: BuiltInRegistries.ITEM.getKey(fallback)
    }

    private fun applyLore(stack: ItemStack, lines: List<Component>) {
        stack.set(DataComponents.LORE, ItemLore(lines))
    }
}
