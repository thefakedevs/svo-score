package ru.lavafrai.svogame.score

import net.minecraft.core.registries.Registries
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.CreativeModeTab
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.entity.BlockEntityType
import net.minecraftforge.common.extensions.IForgeMenuType
import net.minecraftforge.eventbus.api.IEventBus
import net.minecraftforge.registries.DeferredRegister
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.blocks.SvoShopBlock
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import thedarkcolour.kotlinforforge.forge.registerObject

object Registration {
    val BLOCKS: DeferredRegister<Block> = DeferredRegister.create(ForgeRegistries.BLOCKS, SvoScoreMod.MODID)
    val ITEMS: DeferredRegister<Item> = DeferredRegister.create(ForgeRegistries.ITEMS, SvoScoreMod.MODID)
    val BLOCK_ENTITIES: DeferredRegister<BlockEntityType<*>> = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, SvoScoreMod.MODID)
    val MENUS: DeferredRegister<MenuType<*>> = DeferredRegister.create(ForgeRegistries.MENU_TYPES, SvoScoreMod.MODID)
    val CREATIVE_MODE_TABS: DeferredRegister<CreativeModeTab> = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SvoScoreMod.MODID)

    val SVO_SHOP_BLOCK by BLOCKS.registerObject("svo_shop") { SvoShopBlock() }
    val SVO_SHOP_ITEM by ITEMS.registerObject("svo_shop") { BlockItem(SVO_SHOP_BLOCK, Item.Properties()) }

    val SVO_SHOP_BE: BlockEntityType<SvoShopBlockEntity> by BLOCK_ENTITIES.registerObject("svo_shop") {
        BlockEntityType.Builder.of(::SvoShopBlockEntity, SVO_SHOP_BLOCK).build(null)
    }

    val SVO_SHOP_MENU: MenuType<SvoShopMenu> by MENUS.registerObject("svo_shop") {
        IForgeMenuType.create(::SvoShopMenu)
    }

    val SVO_TAB by CREATIVE_MODE_TABS.registerObject("svo_tab") {
        CreativeModeTab.builder()
            .title(Component.literal("SVO Score"))
            .icon { ItemStack(SVO_SHOP_ITEM) }
            .displayItems { _, output ->
                output.accept(SVO_SHOP_ITEM)
            }
            .build()
    }

    fun register(bus: IEventBus) {
        BLOCKS.register(bus)
        ITEMS.register(bus)
        BLOCK_ENTITIES.register(bus)
        MENUS.register(bus)
        CREATIVE_MODE_TABS.register(bus)
    }
}

