@file:Suppress("DEPRECATION", "removal")

package ru.lavafrai.svogame.score

import com.mojang.logging.LogUtils
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraftforge.fml.common.Mod
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.gui.SvoShopScreen
import ru.lavafrai.svogame.score.network.SvoShopNetwork
import thedarkcolour.kotlinforforge.forge.MOD_BUS

@Mod(SvoShopMod.MODID)
class SvoShopMod {
    companion object {
        const val MODID = "svoshop"
        private val logger = LogUtils.getLogger()
    }

    init {
        Registration.register(MOD_BUS)
        MOD_BUS.addListener(this::commonSetup)
        MOD_BUS.addListener(this::clientSetup)
    }

    private fun commonSetup(event: FMLCommonSetupEvent) {
        SvoShopNetwork.register()
        ShopConfigManager.load()
        logger.info("SvoShop started")
    }

    private fun clientSetup(event: FMLClientSetupEvent) {
        event.enqueueWork {
            MenuScreens.register(Registration.SVO_SHOP_MENU, ::SvoShopScreen)
        }
    }
}
