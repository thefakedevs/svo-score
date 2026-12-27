package ru.lavafrai.svogame.score.client

import net.minecraft.resources.ResourceLocation
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.items.CasinoBlockItem
import software.bernie.geckolib.model.GeoModel

class CasinoItemModel : GeoModel<CasinoBlockItem>() {
    override fun getModelResource(animatable: CasinoBlockItem): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "geo/block/casino.geo.json")
    }

    override fun getTextureResource(animatable: CasinoBlockItem): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "textures/block/casino.png")
    }

    override fun getAnimationResource(animatable: CasinoBlockItem): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "animations/block/casino.animation.json")
    }
}
