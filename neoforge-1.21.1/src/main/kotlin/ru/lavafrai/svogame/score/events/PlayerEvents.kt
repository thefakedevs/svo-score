package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.bus.api.SubscribeEvent
import ru.lavafrai.svogame.score.economy.LifePurchaseLimits
import ru.lavafrai.svogame.score.shop.CasinoSessionService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

object PlayerEvents {
    @SubscribeEvent
    fun onRespawn(event: PlayerEvent.PlayerRespawnEvent) {
        val player = event.entity as? ServerPlayer ?: return
        if (!event.isEndConquered) LifePurchaseLimits.reset(player)
    }

    @SubscribeEvent
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        SvoShopSessionService.close(event.entity.uuid)
        CasinoSessionService.close(event.entity.uuid)
    }
}
