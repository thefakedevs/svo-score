package ru.lavafrai.svogame.score.events

import net.minecraftforge.event.TickEvent
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.fml.common.Mod
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.SvoShopSessionService

@Mod.EventBusSubscriber(modid = SvoShopMod.MODID)
object BackendShopRefreshEvents {
    private var ticks = 0

    @SubscribeEvent
    fun onServerTick(event: TickEvent.ServerTickEvent) {
        if (event.phase != TickEvent.Phase.END || !BackendInventoryService.isEnabled()) {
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
