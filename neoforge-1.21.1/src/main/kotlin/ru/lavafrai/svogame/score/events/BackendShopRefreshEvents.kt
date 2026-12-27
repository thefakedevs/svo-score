package ru.lavafrai.svogame.score.events

import net.neoforged.neoforge.event.tick.ServerTickEvent
import net.neoforged.bus.api.SubscribeEvent
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

object BackendShopRefreshEvents {
    private var ticks = 0

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        if (!BackendInventoryService.isEnabled()) {
            return
        }

        ticks++
        val interval = BackendInventoryService.refreshIntervalTicks()
        if (ticks < interval) {
            return
        }
        ticks = 0

        SvoShopSessionService.refreshAllAsync(event.server.playerList.players) { player, snapshot ->
            SvoShopNetwork.sendToPlayer(player, SvoShopSnapshotPacket(snapshot))
        }
    }
}
