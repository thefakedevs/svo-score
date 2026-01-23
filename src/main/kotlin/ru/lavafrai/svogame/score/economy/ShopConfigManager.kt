package ru.lavafrai.svogame.score.economy

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.TagParser
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.loading.FMLPaths
import net.minecraftforge.registries.ForgeRegistries

object ShopConfigManager {
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val configFile = FMLPaths.CONFIGDIR.get().resolve("svo_shop.json").toFile()

    private var cachedTabs: List<ShopTab> = listOf()

    fun getTabs(): List<ShopTab> {
        return cachedTabs
    }

    fun setTabs(tabs: List<ShopTab>) {
        cachedTabs = tabs
    }

    fun getFilteredTabs(player: Player): List<ShopTab> {
        return cachedTabs.mapNotNull { tab ->
            if (tab.filters.isNotEmpty() && !checkFilters(player, tab.filters)) return@mapNotNull null

            val validItems = tab.items.mapNotNull { item ->
                if (shouldFilterItem(player, item)) return@mapNotNull null
                val stack = item.copy()
                stack
            }

            if (validItems.isEmpty()) return@mapNotNull null

            ShopTab(tab.icon, tab.name, listOf(), validItems)
        }
    }

    private fun shouldFilterItem(player: Player, item: ItemStack): Boolean {
        val tag = item.tag ?: return false
        if (!tag.contains("svo_shop_filters", 9)) return false

        val filtersList = tag.getList("svo_shop_filters", 8)
        if (filtersList.isEmpty()) return false

        val filters = filtersList.map { it.asString }
        return !checkFilters(player, filters)
    }

    fun checkFilters(player: Player, filters: List<String>): Boolean {
        return filters.any { filter ->
            if (filter.startsWith("team:")) {
                val pattern = filter.substring("team:".length)
                val team = player.team ?: return@any false
                if (pattern.endsWith("*")) {
                    team.name.startsWith(pattern.dropLast(1))
                } else {
                    team.name == pattern
                }
            } else {
                false
            }
        }
    }

    fun load() {
        if (!configFile.exists()) {
            createDefaultConfig()
        }

        try {
            val config = gson.fromJson(configFile.readText(), ShopConfig::class.java)
            cachedTabs = parseConfig(config)
        } catch (e: Exception) {
            e.printStackTrace()
            throw e
        }
    }

    private fun createDefaultConfig() {
        val default = ShopConfig(
            listOf(
                ShopTabConfig("resources", "Resources", "minecraft:diamond", items = listOf(
                    ShopItemConfig("minecraft:diamond", 1, 1000),
                    ShopItemConfig("minecraft:gold_ingot", 2, 100),
                    ShopItemConfig("minecraft:iron_ingot", 4, 50),
                    ShopItemConfig("minecraft:coal", 16, 20)
                )),
                ShopTabConfig("food", "Food", "minecraft:apple", items = listOf(
                    ShopItemConfig("minecraft:apple", 3, 10),
                    ShopItemConfig("minecraft:bread", 2, 5),
                    ShopItemConfig("minecraft:cooked_beef", 1, 15)
                )),
                ShopTabConfig("combat", "Combat", "minecraft:iron_sword", items = listOf(
                    ShopItemConfig("minecraft:iron_sword", 1, 200),
                    ShopItemConfig("minecraft:shield", 1, 150),
                    ShopItemConfig("minecraft:bow", 1, 100),
                    ShopItemConfig("minecraft:arrow", 16, 40)
                ))
            )
        )
        configFile.parentFile.mkdirs()
        configFile.writeText(gson.toJson(default))
    }

    private fun parseConfig(config: ShopConfig): List<ShopTab> {
        return config.tabs.map { tabConfig ->
            for (filter in tabConfig.filters) validateFilter(filter)

            val iconItem = ForgeRegistries.ITEMS.getValue(ResourceLocation(tabConfig.icon)) ?: net.minecraft.world.item.Items.BARRIER
            val items = tabConfig.items.mapNotNull { itemConfig ->
                val item = ForgeRegistries.ITEMS.getValue(ResourceLocation(itemConfig.item)) ?: return@mapNotNull null
                val stack = ItemStack(item, itemConfig.count)

                if (itemConfig.nbt != null) {
                    try {
                        val tag = TagParser.parseTag(itemConfig.nbt)
                        stack.tag = tag
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }

                // Добавляем пользовательский lore
                val tag = stack.orCreateTag
                if (itemConfig.lore.isNotEmpty()) {
                    val display = if (tag.contains("display", 10)) tag.getCompound("display") else {
                        val d = CompoundTag()
                        tag.put("display", d)
                        d
                    }

                    val loreList = if (display.contains("Lore", 9)) display.getList("Lore", 8) else {
                        val newLore = ListTag()
                        display.put("Lore", newLore)
                        newLore
                    }

                    itemConfig.lore.forEach {
                        loreList.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(it))))
                    }
                }

                // Добавляем цену и форматируем для магазина через сервис
                ShopTransactionService.formatTradeItem(stack, itemConfig.price)

                // Добавляем фильтры
                if (itemConfig.filters.isNotEmpty()) {
                    val filtersList = ListTag()
                    itemConfig.filters.forEach {
                        validateFilter(it)
                        filtersList.add(StringTag.valueOf(it))
                    }
                    tag.put("svo_shop_filters", filtersList)
                }

                stack
            }
            ShopTab(ItemStack(iconItem), Component.literal(tabConfig.name), tabConfig.filters, items)
        }
    }

    private fun validateFilter(filter: String) {
        if (filter.startsWith("team:")) return
        throw RuntimeException("Unknown shop filter: $filter")
    }
}
