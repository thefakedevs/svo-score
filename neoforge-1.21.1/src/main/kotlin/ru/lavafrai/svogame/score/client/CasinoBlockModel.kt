package ru.lavafrai.svogame.score.client

import net.minecraft.resources.ResourceLocation
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.blocks.CasinoBlockEntity
import software.bernie.geckolib.model.GeoModel

class CasinoBlockModel : GeoModel<CasinoBlockEntity>() {
    override fun getModelResource(animatable: CasinoBlockEntity): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "geo/block/casino.geo.json")
    }

    override fun getTextureResource(animatable: CasinoBlockEntity): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "textures/block/casino.png")
    }

    override fun getAnimationResource(animatable: CasinoBlockEntity): ResourceLocation {
        return ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "animations/block/casino.animation.json")
    }
}
