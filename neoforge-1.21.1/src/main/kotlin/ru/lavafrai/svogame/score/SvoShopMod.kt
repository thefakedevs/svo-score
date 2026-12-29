@file:Suppress("DEPRECATION", "removal")

package ru.lavafrai.svogame.score

import com.mojang.logging.LogUtils
import net.neoforged.fml.common.Mod
import net.neoforged.api.distmarker.Dist
import net.neoforged.bus.api.IEventBus
import net.neoforged.fml.ModContainer
import net.neoforged.fml.loading.FMLEnvironment
import net.neoforged.neoforge.common.NeoForge
import ru.lavafrai.svogame.score.client.ShopClientRegistration
import ru.lavafrai.svogame.score.events.BackendShopRefreshEvents
import ru.lavafrai.svogame.score.events.DisabledShopEvents
import ru.lavafrai.svogame.score.events.PlayerEvents
import ru.lavafrai.svogame.score.events.SvoShopEventHandler
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.config.ModConfigEvent
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.config.SvoShopClientConfig
import ru.lavafrai.svogame.score.config.SvoShopGameRules
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.shop.BackendKitCatalogProvider
import ru.lavafrai.svogame.score.shop.S3KitStorageService

@Mod(SvoShopMod.MODID)
class SvoShopMod(bus: IEventBus, container: ModContainer) {
    companion object {
        const val MODID = "svoshop"
        private val logger = LogUtils.getLogger()
        @Volatile
        var serverEnabled = false
            private set
    }

    init {
        container.registerConfig(ModConfig.Type.COMMON, SvoShopCommonConfig.SPEC, "svoshop-common.toml")
        Registration.register(bus)
        bus.addListener(this::commonSetup)
        bus.addListener(this::onConfigLoading)
        bus.addListener(this::onConfigReloading)
        bus.addListener(SvoShopNetwork::register)
        if (FMLEnvironment.dist == Dist.CLIENT) {
            container.registerConfig(ModConfig.Type.CLIENT, SvoShopClientConfig.spec, "svoshop-client.toml")
            ShopClientRegistration.register(bus)
        }
    }

    private fun commonSetup(event: FMLCommonSetupEvent) {
        event.enqueueWork {
            SvoShopGameRules.register()
        }
    }

    private fun onConfigLoading(event: ModConfigEvent.Loading) {
        if (event.config.modId == MODID && event.config.type == ModConfig.Type.COMMON) {
            // Keep the registries and wire protocol identical on every server. A lobby
            // only needs to clear any HUD state retained during a proxy transfer.
            serverEnabled = SvoShopCommonConfig.serverEnabled.get()
            if (serverEnabled) {
                ShopConfigManager.registerProvider(BackendKitCatalogProvider)
                NeoForge.EVENT_BUS.register(SvoShopEventHandler)
                NeoForge.EVENT_BUS.register(PlayerEvents)
                NeoForge.EVENT_BUS.register(BackendShopRefreshEvents)
                S3KitStorageService.initialize()
                logger.info("SvoShop started")
            } else {
                NeoForge.EVENT_BUS.register(DisabledShopEvents)
                logger.info("SvoShop disabled on this server (serverEnabled=false)")
            }
        }
    }

    private fun onConfigReloading(event: ModConfigEvent.Reloading) {
        if (event.config.modId == MODID && event.config.type == ModConfig.Type.COMMON) {
            if (serverEnabled != SvoShopCommonConfig.serverEnabled.get()) {
                logger.warn("Restart the server to apply the change to serverEnabled")
            }
            if (serverEnabled) S3KitStorageService.initialize()
        }
    }
}
