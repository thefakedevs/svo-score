package ru.lavafrai.svogame.score.events

import net.minecraft.server.level.ServerPlayer
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket

/** No balance read or update, even if this player just left an active match. */
object DisabledShopEvents {
    @SubscribeEvent
    fun onLogin(event: PlayerEvent.PlayerLoggedInEvent) = hide(event)

    @SubscribeEvent
    fun onRespawn(event: PlayerEvent.PlayerRespawnEvent) = hide(event)

    @SubscribeEvent
    fun onDimensionChange(event: PlayerEvent.PlayerChangedDimensionEvent) = hide(event)

    private fun hide(event: PlayerEvent) {
        val player = event.entity as? ServerPlayer ?: return
        SvoShopNetwork.sendToPlayer(player, SvoBalanceHudVisibilityPacket(false))
    }
}
