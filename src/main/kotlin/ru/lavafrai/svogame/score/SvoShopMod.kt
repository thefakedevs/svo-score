@file:Suppress("DEPRECATION", "removal")

package ru.lavafrai.svogame.score

import com.mojang.logging.LogUtils
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.ModLoadingContext
import net.minecraftforge.fml.config.ModConfig
import net.minecraftforge.fml.event.config.ModConfigEvent
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import ru.lavafrai.svogame.score.config.SvoShopGameRules
import ru.lavafrai.svogame.score.client.CasinoBlockRenderer
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.gui.CasinoScreen
import ru.lavafrai.svogame.score.gui.SvoShopScreen
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import ru.lavafrai.svogame.score.shop.BackendKitCatalogProvider
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import thedarkcolour.kotlinforforge.forge.MOD_BUS

@Mod(SvoShopMod.MODID)
class SvoShopMod {
    companion object {
        const val MODID = "svoshop"
        private val logger = LogUtils.getLogger()
    }

    init {
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, SvoShopCommonConfig.SPEC, "svoshop-common.toml")
        SvoShopGameRules.register()
        Registration.register(MOD_BUS)
        MOD_BUS.addListener(this::commonSetup)
        MOD_BUS.addListener(this::clientSetup)
        MOD_BUS.addListener(this::onConfigLoading)
        MOD_BUS.addListener(this::onConfigReloading)
    }

    private fun commonSetup(event: FMLCommonSetupEvent) {
        event.enqueueWork {
            SvoShopNetwork.register()
            ShopConfigManager.registerProvider(BackendKitCatalogProvider)
            ShopConfigManager.load()
            logger.info("SvoShop started")
        }
    }

    private fun onConfigLoading(event: ModConfigEvent.Loading) {
        if (event.config.modId == MODID && event.config.type == ModConfig.Type.COMMON) {
            S3KitStorageService.initialize()
        }
    }

    private fun onConfigReloading(event: ModConfigEvent.Reloading) {
        if (event.config.modId == MODID && event.config.type == ModConfig.Type.COMMON) {
            S3KitStorageService.initialize()
        }
    }

    private fun clientSetup(event: FMLClientSetupEvent) {
        event.enqueueWork {
            MenuScreens.register(Registration.SVO_SHOP_MENU, ::SvoShopScreen)
            MenuScreens.register(Registration.CASINO_MENU, ::CasinoScreen)
            BlockEntityRenderers.register(Registration.CASINO_BE) { CasinoBlockRenderer() }
        }
    }
}
