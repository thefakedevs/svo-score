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
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension
import net.neoforged.bus.api.IEventBus
import net.neoforged.neoforge.registries.DeferredRegister
import ru.lavafrai.svogame.score.blocks.CasinoBlock
import ru.lavafrai.svogame.score.blocks.CasinoBlockEntity
import ru.lavafrai.svogame.score.blocks.SvoShopBlock
import ru.lavafrai.svogame.score.blocks.SvoShopBlockEntity
import ru.lavafrai.svogame.score.gui.CasinoMenu
import ru.lavafrai.svogame.score.gui.SvoShopMenu
import ru.lavafrai.svogame.score.items.CasinoBlockItem
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem
import thedarkcolour.kotlinforforge.neoforge.forge.getValue

object Registration {
    val BLOCKS: DeferredRegister<Block> = DeferredRegister.create(Registries.BLOCK, SvoShopMod.MODID)
    val ITEMS: DeferredRegister<Item> = DeferredRegister.create(Registries.ITEM, SvoShopMod.MODID)
    val BLOCK_ENTITIES: DeferredRegister<BlockEntityType<*>> = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SvoShopMod.MODID)
    val MENUS: DeferredRegister<MenuType<*>> = DeferredRegister.create(Registries.MENU, SvoShopMod.MODID)
    val CREATIVE_MODE_TABS: DeferredRegister<CreativeModeTab> = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SvoShopMod.MODID)

    val SVO_SHOP_BLOCK by BLOCKS.register("svo_shop") { _ -> SvoShopBlock() }
    val SVO_SHOP_ITEM by ITEMS.register("svo_shop") { _ -> BlockItem(SVO_SHOP_BLOCK, Item.Properties()) }
    val CASINO_BLOCK by BLOCKS.register("casino") { _ -> CasinoBlock() }
    val CASINO_ITEM by ITEMS.register("casino") { _ -> CasinoBlockItem(CASINO_BLOCK, Item.Properties()) }
    val ASSET_ICON_ITEM by ITEMS.register("asset_icon") { _ -> NetworkAssetIconItem(Item.Properties()) }
    val SVO_SHOP_BE: BlockEntityType<SvoShopBlockEntity> by BLOCK_ENTITIES.register("svo_shop") { _ ->
        BlockEntityType.Builder.of(::SvoShopBlockEntity, SVO_SHOP_BLOCK).build(null)
    }
    val CASINO_BE: BlockEntityType<CasinoBlockEntity> by BLOCK_ENTITIES.register("casino") { _ ->
        BlockEntityType.Builder.of(::CasinoBlockEntity, CASINO_BLOCK).build(null)
    }
    val SVO_SHOP_MENU: MenuType<SvoShopMenu> by MENUS.register("svo_shop") { _ ->
        IMenuTypeExtension.create(::SvoShopMenu)
    }
    val CASINO_MENU: MenuType<CasinoMenu> by MENUS.register("casino") { _ ->
        IMenuTypeExtension.create(::CasinoMenu)
    }
    val SVO_TAB by CREATIVE_MODE_TABS.register("svo_tab") { _ ->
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
