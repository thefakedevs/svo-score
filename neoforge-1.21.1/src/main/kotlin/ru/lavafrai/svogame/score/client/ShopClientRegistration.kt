package ru.lavafrai.svogame.score.client

import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.client.event.EntityRenderersEvent
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent
import net.neoforged.neoforge.common.NeoForge
import ru.lavafrai.svogame.score.Registration
import ru.lavafrai.svogame.gameMod.trigger.client.TriggerHud
import ru.lavafrai.svogame.score.gui.SvoShopClientState
import ru.lavafrai.svogame.score.gui.CasinoScreen
import ru.lavafrai.svogame.score.gui.SvoShopScreen

object ShopClientRegistration {
    fun register(bus: IEventBus) {
        bus.addListener(::screens)
        bus.addListener(::renderers)
        bus.addListener(::extensions)
        TriggerHud.balance = {
            if (SvoShopClientState.balanceHudVisible) SvoShopClientState.balanceText else null
        }
        NeoForge.EVENT_BUS.register(BalanceHudOverlay)
        NeoForge.EVENT_BUS.register(CasinoOpeningWorldRenderer)
        NeoForge.EVENT_BUS.register(SvoShopClientEventHandler)
    }

    private fun screens(event: RegisterMenuScreensEvent) {
        event.register(Registration.SVO_SHOP_MENU, ::SvoShopScreen)
        event.register(Registration.CASINO_MENU, ::CasinoScreen)
    }

    private fun renderers(event: EntityRenderersEvent.RegisterRenderers) {
        event.registerBlockEntityRenderer(Registration.CASINO_BE) { CasinoBlockRenderer() }
    }

    private fun extensions(event: RegisterClientExtensionsEvent) {
        event.registerItem(CasinoItemClientExtensions, Registration.CASINO_ITEM)
        event.registerItem(AssetIconItemClientExtensions, Registration.ASSET_ICON_ITEM)
    }
}
