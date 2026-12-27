package ru.lavafrai.svogame.score.shop

import net.minecraft.server.level.ServerPlayer
import ru.lavafrai.svogame.score.economy.ShopTab

fun interface SvoShopCatalogProvider {
    suspend fun getTabs(player: ServerPlayer): List<ShopTab>
}
