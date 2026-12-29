package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.bus.api.EventPriority
import net.neoforged.neoforge.event.server.ServerStoppedEvent
import ru.lavafrai.svogame.score.loadout.LoadoutHistory
import ru.lavafrai.svogame.score.loadout.LoadoutService
import ru.lavafrai.svogame.score.economy.LifePurchaseLimits
import ru.lavafrai.svogame.score.shop.CasinoSessionService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

object PlayerEvents {
    @SubscribeEvent
    fun onLogin(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity as? ServerPlayer ?: return
        LoadoutHistory.onLogin(player)
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    fun onRespawn(event: PlayerEvent.PlayerRespawnEvent) {
        val player = event.entity as? ServerPlayer ?: return
        if (event.isEndConquered) return
        LifePurchaseLimits.reset(player)
        LoadoutService.onRespawn(player)
    }

    @SubscribeEvent
    fun onStopped(event: ServerStoppedEvent) {
        LoadoutService.clear()
    }

    @SubscribeEvent
    fun onPlayerLoggedOut(event: PlayerEvent.PlayerLoggedOutEvent) {
        LoadoutService.close(event.entity.uuid)
        SvoShopSessionService.close(event.entity.uuid)
        CasinoSessionService.close(event.entity.uuid)
    }
}
