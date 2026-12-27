package ru.lavafrai.svogame.score.client

import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent
import net.neoforged.bus.api.SubscribeEvent
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState

object SvoShopClientEventHandler {
    @SubscribeEvent
    fun onClientLogin(event: ClientPlayerNetworkEvent.LoggingIn) {
        SvoShopClientState.resetServerState()
    }

    @SubscribeEvent
    fun onClientLogout(event: ClientPlayerNetworkEvent.LoggingOut) {
        SvoShopClientState.resetServerState()
    }
}
