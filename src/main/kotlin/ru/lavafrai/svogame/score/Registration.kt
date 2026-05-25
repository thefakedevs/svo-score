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
import ru.lavafrai.svogame.score.blocks.CasinoBlock
import ru.lavafrai.svogame.score.blocks.CasinoBlockEntity
import ru.lavafrai.svogame.score.blocks.SvoShopBlock
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity
import ru.lavafrai.svogame.score.gui.CasinoMenu
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.items.CasinoBlockItem
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem
import thedarkcolour.kotlinforforge.forge.registerObject

object Registration {
    val BLOCKS: DeferredRegister<Block> = DeferredRegister.create(ForgeRegistries.BLOCKS, SvoShopMod.MODID)
    val ITEMS: DeferredRegister<Item> = DeferredRegister.create(ForgeRegistries.ITEMS, SvoShopMod.MODID)
    val BLOCK_ENTITIES: DeferredRegister<BlockEntityType<*>> = DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, SvoShopMod.MODID)
    val MENUS: DeferredRegister<MenuType<*>> = DeferredRegister.create(ForgeRegistries.MENU_TYPES, SvoShopMod.MODID)
    val CREATIVE_MODE_TABS: DeferredRegister<CreativeModeTab> = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SvoShopMod.MODID)

    val SVO_SHOP_BLOCK by BLOCKS.registerObject("svo_shop") { SvoShopBlock() }
    val SVO_SHOP_ITEM by ITEMS.registerObject("svo_shop") { BlockItem(SVO_SHOP_BLOCK, Item.Properties()) }
    val CASINO_BLOCK by BLOCKS.registerObject("casino") { CasinoBlock() }
    val CASINO_ITEM by ITEMS.registerObject("casino") { CasinoBlockItem(CASINO_BLOCK, Item.Properties()) }
    val ASSET_ICON_ITEM by ITEMS.registerObject("asset_icon") { NetworkAssetIconItem(Item.Properties()) }
    val SVO_SHOP_BE: BlockEntityType<SvoShopBlockEntity> by BLOCK_ENTITIES.registerObject("svo_shop") {
        BlockEntityType.Builder.of(::SvoShopBlockEntity, SVO_SHOP_BLOCK).build(null)
    }
    val CASINO_BE: BlockEntityType<CasinoBlockEntity> by BLOCK_ENTITIES.registerObject("casino") {
        BlockEntityType.Builder.of(::CasinoBlockEntity, CASINO_BLOCK).build(null)
    }
    val SVO_SHOP_MENU: MenuType<SvoShopMenu> by MENUS.registerObject("svo_shop") {
        IForgeMenuType.create(::SvoShopMenu)
    }
    val CASINO_MENU: MenuType<CasinoMenu> by MENUS.registerObject("casino") {
        IForgeMenuType.create(::CasinoMenu)
    }
    val SVO_TAB by CREATIVE_MODE_TABS.registerObject("svo_tab") {
        CreativeModeTab.builder()
            .title(Component.translatable("item_group.svoshop.svo_tab"))
            .icon { ItemStack(SVO_SHOP_ITEM) }
            .displayItems { _, output ->
                output.accept(SVO_SHOP_ITEM)
                output.accept(CASINO_ITEM)
                output.accept(ASSET_ICON_ITEM)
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
