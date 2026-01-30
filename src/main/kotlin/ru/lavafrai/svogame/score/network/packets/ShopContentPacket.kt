package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.FriendlyByteBuf
import net.minecraft.world.item.ItemStack
import net.minecraftforge.network.NetworkEvent
import ru.lavafrai.svogame.score.economy.ShopConfigManager
import ru.lavafrai.svogame.score.economy.ShopTab
import ru.lavafrai.svogame.score.economy.ShopTransactionService
import java.util.function.Supplier

class ShopContentPacket(val tabs: List<ShopTab>) {

    companion object {
        fun encode(msg: ShopContentPacket, buffer: FriendlyByteBuf) {
            buffer.writeInt(msg.tabs.size)
            msg.tabs.forEach { tab ->
                buffer.writeItem(tab.icon)
                buffer.writeComponent(tab.name)
                // Write products as formatted ItemStacks
                buffer.writeInt(tab.products.size)
                tab.products.forEach { product ->
                    buffer.writeItem(ShopTransactionService.formatTradeProduct(product))
                }
            }
        }

        fun decode(buffer: FriendlyByteBuf): ShopContentPacket {
            val size = buffer.readInt()
            val tabs = ArrayList<ShopTab>(size)
            for (i in 0 until size) {
                val icon = buffer.readItem()
                val name = buffer.readComponent()
                // Read items (they are already formatted as ItemStacks from the server)
                val itemsSize = buffer.readInt()
                val items = ArrayList<ItemStack>(itemsSize)
                for (j in 0 until itemsSize) {
                    items.add(buffer.readItem())
                }
                // On client side, we need to convert ItemStacks back to ShopProducts
                val products = items.map { itemStack ->
                    val price = itemStack.tag?.getInt("price") ?: 0
                    val filters = mutableListOf<String>()
                    if (itemStack.tag?.contains("svo_shop_filters", 9) == true) {
                        val filtersList = itemStack.tag!!.getList("svo_shop_filters", 8)
                        for (k in 0 until filtersList.size) {
                            filters.add(filtersList.getString(k))
                        }
                    }
                    
                    // Определяем тип продукта по NBT-тегу
                    val productType = itemStack.tag?.getString("svo_shop_product_type") ?: "item"
                    
                    when (productType) {
                        "entity" -> {
                            val entityType = itemStack.tag?.getString("svo_shop_entity_type") ?: "minecraft:pig"
                            val spawnCategories = mutableListOf<String>()
                            if (itemStack.tag?.contains("svo_shop_spawn_categories", 9) == true) {
                                val categoriesList = itemStack.tag!!.getList("svo_shop_spawn_categories", 8)
                                for (k in 0 until categoriesList.size) {
                                    spawnCategories.add(categoriesList.getString(k))
                                }
                            }
                            val entityNbt = itemStack.tag?.getCompound("svo_shop_entity_nbt")
                            
                            // Создаем копию displayItem без строки с ценой в lore
                            val cleanDisplayItem = itemStack.copy()
                            val tag = cleanDisplayItem.tag
                            if (tag != null && tag.contains("display", 10)) {
                                val display = tag.getCompound("display")
                                if (display.contains("Lore", 9)) {
                                    val lore = display.getList("Lore", 8)
                                    // Удаляем последнюю строку (цену), если она есть
                                    if (lore.isNotEmpty()) {
                                        lore.removeAt(lore.size - 1)
                                    }
                                }
                            }
                            
                            ru.lavafrai.svogame.score.economy.ShopProduct.EntityProduct(
                                entityType = net.minecraft.resources.ResourceLocation(entityType),
                                displayItem = cleanDisplayItem,
                                spawnCategories = spawnCategories,
                                nbt = entityNbt,
                                price = price,
                                filters = filters,
                                lore = listOf()
                            )
                        }
                        else -> {
                            // Создаем копию itemStack без строки с ценой в lore
                            val cleanStack = itemStack.copy()
                            val tag = cleanStack.tag
                            if (tag != null && tag.contains("display", 10)) {
                                val display = tag.getCompound("display")
                                if (display.contains("Lore", 9)) {
                                    val lore = display.getList("Lore", 8)
                                    // Удаляем последнюю строку (цену), если она есть
                                    if (lore.isNotEmpty()) {
                                        lore.removeAt(lore.size - 1)
                                    }
                                }
                            }
                            
                            ru.lavafrai.svogame.score.economy.ShopProduct.ItemProduct(
                                itemStack = cleanStack,
                                price = price,
                                filters = filters,
                                lore = listOf()
                            )
                        }
                    }
                }
                tabs.add(ShopTab(icon, name, listOf(), products))
            }
            return ShopContentPacket(tabs)
        }

        fun handle(msg: ShopContentPacket, ctx: Supplier<NetworkEvent.Context>) {
            ctx.get().enqueueWork {
                ShopConfigManager.setTabs(msg.tabs)

                // Обновляем открытый GUI магазина, если он есть
                val mc = net.minecraft.client.Minecraft.getInstance()
                if (mc.screen is ru.lavafrai.svogame.score.gui.SvoShopScreen) {
                    (mc.screen as ru.lavafrai.svogame.score.gui.SvoShopScreen).refreshShopContent()
                }
            }
            ctx.get().packetHandled = true
        }
    }
}