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
import org.slf4j.LoggerFactory

object ShopConfigManager {
    private val LOGGER = LoggerFactory.getLogger(ShopConfigManager::class.java)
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

            val validProducts = tab.products.mapNotNull { product ->
                if (product.filters.isNotEmpty() && !checkFilters(player, product.filters)) {
                    return@mapNotNull null
                }
                product
            }

            if (validProducts.isEmpty()) return@mapNotNull null

            ShopTab(tab.icon, tab.name, listOf(), validProducts)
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
            LOGGER.info("Config file not found, creating default config at: ${configFile.absolutePath}")
            createDefaultConfig()
        }

        try {
            LOGGER.info("Loading shop configuration from: ${configFile.absolutePath}")
            val config = gson.fromJson(configFile.readText(), ShopConfig::class.java)
            
            LOGGER.info("Loaded ${config.spawnPlatforms.size} spawn platforms")
            // Загрузка платформ спавна
            val platforms = config.spawnPlatforms.map { platformConfig ->
                SpawnPlatform.create(
                    name = platformConfig.name,
                    category = platformConfig.category,
                    x = platformConfig.x,
                    y = platformConfig.y,
                    z = platformConfig.z,
                    worldLocation = ResourceLocation(platformConfig.world),
                    checkRadius = platformConfig.checkRadius,
                    yaw = platformConfig.yaw
                )
            }
            SpawnPlatformManager.setPlatforms(platforms)
            
            LOGGER.info("Parsing ${config.tabs.size} shop tabs")
            cachedTabs = parseConfig(config)
            LOGGER.info("Successfully loaded ${cachedTabs.size} shop tabs with ${cachedTabs.sumOf { it.products.size }} products")
        } catch (e: Exception) {
            LOGGER.error("Failed to load shop configuration", e)
            e.printStackTrace()
            throw e
        }
    }

    /**
     * Перезагружает конфигурацию магазина.
     * В отличие от load(), не выбрасывает исключение при ошибке,
     * а возвращает сообщение об ошибке и сохраняет старый конфиг.
     * @return null если успешно, иначе сообщение об ошибке
     */
    fun reload(): String? {
        if (!configFile.exists()) {
            return "Config file not found: ${configFile.absolutePath}"
        }

        // Сохраняем старый конфиг на случай ошибки
        val oldTabs = cachedTabs
        val oldPlatforms = SpawnPlatformManager.getPlatforms()

        try {
            LOGGER.info("Reloading shop configuration from: ${configFile.absolutePath}")
            val config = gson.fromJson(configFile.readText(), ShopConfig::class.java)
            
            LOGGER.info("Loaded ${config.spawnPlatforms.size} spawn platforms")
            // Загрузка платформ спавна
            val platforms = config.spawnPlatforms.map { platformConfig ->
                SpawnPlatform.create(
                    name = platformConfig.name,
                    category = platformConfig.category,
                    x = platformConfig.x,
                    y = platformConfig.y,
                    z = platformConfig.z,
                    worldLocation = ResourceLocation(platformConfig.world),
                    checkRadius = platformConfig.checkRadius,
                    yaw = platformConfig.yaw
                )
            }
            SpawnPlatformManager.setPlatforms(platforms)
            
            LOGGER.info("Parsing ${config.tabs.size} shop tabs")
            cachedTabs = parseConfig(config)
            LOGGER.info("Successfully reloaded ${cachedTabs.size} shop tabs with ${cachedTabs.sumOf { it.products.size }} products")
            return null
        } catch (e: Exception) {
            LOGGER.error("Failed to reload shop configuration, keeping old config", e)
            // Восстанавливаем старый конфиг
            cachedTabs = oldTabs
            SpawnPlatformManager.setPlatforms(oldPlatforms)
            return "Error: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun createDefaultConfig() {
        val default = ShopConfig(
            tabs = listOf(
                ShopTabConfig("resources", "Resources", "minecraft:diamond", products = listOf(
                    ShopProductConfig(type = "item", item = "minecraft:diamond", count = 1, price = 1000),
                    ShopProductConfig(type = "item", item = "minecraft:gold_ingot", count = 2, price = 100),
                    ShopProductConfig(type = "item", item = "minecraft:iron_ingot", count = 4, price = 50),
                    ShopProductConfig(type = "item", item = "minecraft:coal", count = 16, price = 20)
                )),
                ShopTabConfig("food", "Food", "minecraft:apple", products = listOf(
                    ShopProductConfig(type = "item", item = "minecraft:apple", count = 3, price = 10),
                    ShopProductConfig(type = "item", item = "minecraft:bread", count = 2, price = 5),
                    ShopProductConfig(type = "item", item = "minecraft:cooked_beef", count = 1, price = 15)
                )),
                ShopTabConfig("combat", "Combat", "minecraft:iron_sword", products = listOf(
                    ShopProductConfig(type = "item", item = "minecraft:iron_sword", count = 1, price = 200),
                    ShopProductConfig(type = "item", item = "minecraft:shield", count = 1, price = 150),
                    ShopProductConfig(type = "item", item = "minecraft:bow", count = 1, price = 100),
                    ShopProductConfig(type = "item", item = "minecraft:arrow", count = 16, price = 40)
                )),
                ShopTabConfig("entities", "Entities", "minecraft:saddle", products = listOf(
                    ShopProductConfig(
                        type = "entity",
                        entityType = "minecraft:horse",
                        displayItem = "minecraft:saddle",
                        displayCount = 1,
                        spawnCategories = listOf("animals"),
                        price = 500,
                        filters = listOf(),
                        nbt = "{Tame:1b,CustomName:'{\"text\":\"Боевой конь\"}',Attributes:[{Name:\"generic.movement_speed\",Base:0.35}]}",
                        lore = listOf("Прирученная лошадь", "Увеличенная скорость")
                    ),
                    ShopProductConfig(
                        type = "entity",
                        entityType = "minecraft:cow",
                        displayItem = "minecraft:leather",
                        displayCount = 1,
                        spawnCategories = listOf("animals"),
                        price = 100,
                        filters = listOf(),
                        nbt = "{CustomName:'{\"text\":\"Молочная корова\"}'}",
                        lore = listOf("Корова для фермы")
                    )
                ))
            ),
            spawnPlatforms = listOf(
                SpawnPlatformConfig(
                    name = "Платформа животных 1",
                    category = "animals",
                    x = 0.5,
                    y = 64.0,
                    z = 0.5,
                    world = "minecraft:overworld",
                    checkRadius = 5.0,
                    yaw = 0.0f
                ),
                SpawnPlatformConfig(
                    name = "Платформа животных 2",
                    category = "animals",
                    x = 10.5,
                    y = 64.0,
                    z = 0.5,
                    world = "minecraft:overworld",
                    checkRadius = 5.0,
                    yaw = 90.0f
                )
            )
        )
        configFile.parentFile.mkdirs()
        configFile.writeText(gson.toJson(default))
    }

    private fun parseConfig(config: ShopConfig): List<ShopTab> {
        return config.tabs.map { tabConfig ->
            LOGGER.debug("Parsing tab: ${tabConfig.name} with ${tabConfig.products.size} products")
            for (filter in tabConfig.filters) validateFilter(filter)

            val iconItem = ForgeRegistries.ITEMS.getValue(ResourceLocation(tabConfig.icon)) ?: net.minecraft.world.item.Items.BARRIER
            val products = tabConfig.products.mapNotNull { productConfig ->
                parseProduct(productConfig)
            }
            
            LOGGER.debug("Tab ${tabConfig.name} has ${products.size} valid products after parsing")
            ShopTab(ItemStack(iconItem), Component.literal(tabConfig.name), tabConfig.filters, products)
        }
    }
    
    private fun parseProduct(config: ShopProductConfig): ShopProduct? {
        return when (config.type) {
            "item" -> parseItemProduct(config)
            "entity" -> parseEntityProduct(config)
            else -> {
                throw RuntimeException("Unknown product type: ${config.type}")
            }
        }
    }
    
    private fun parseItemProduct(config: ShopProductConfig): ShopProduct.ItemProduct? {
        if (config.item == null) {
            throw RuntimeException("Item product must have 'item' field")
        }
        
        val item = ForgeRegistries.ITEMS.getValue(ResourceLocation(config.item))
        if (item == null) {
            LOGGER.warn("Item not found in registry: ${config.item}")
            return null
        }
        val stack = ItemStack(item, config.count)
        
        if (config.nbt != null) {
            try {
                val tag = TagParser.parseTag(config.nbt)
                stack.tag = tag
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        
        // Применяем displayName если указан
        if (config.displayName != null) {
            stack.setHoverName(Component.literal(config.displayName))
        }
        
        return ShopProduct.ItemProduct(
            itemStack = stack,
            price = config.price,
            filters = config.filters,
            lore = config.lore
        )
    }
    
    private fun parseEntityProduct(config: ShopProductConfig): ShopProduct.EntityProduct? {
        if (config.entityType == null) {
            throw RuntimeException("Entity product must have 'entityType' field")
        }
        
        if (config.spawnCategories.isEmpty()) {
            throw RuntimeException("Entity product must have 'spawnCategories' field")
        }
        
        val displayItemName = config.displayItem ?: config.entityType
        LOGGER.debug("Parsing entity product: ${config.entityType}, displayItem: $displayItemName")
        val displayItem = ForgeRegistries.ITEMS.getValue(ResourceLocation(displayItemName)) 
            ?: ForgeRegistries.ITEMS.getValue(ResourceLocation("minecraft:barrier"))
            ?: net.minecraft.world.item.Items.BARRIER
        val displayStack = ItemStack(displayItem, config.displayCount)
        
        // Применяем displayName если указан
        if (config.displayName != null) {
            displayStack.setHoverName(Component.literal(config.displayName))
        }
        
        val nbtTag = if (config.nbt != null) {
            try {
                TagParser.parseTag(config.nbt)
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        } else null
        
        return ShopProduct.EntityProduct(
            entityType = ResourceLocation(config.entityType),
            displayItem = displayStack,
            spawnCategories = config.spawnCategories,
            nbt = nbtTag,
            price = config.price,
            filters = config.filters,
            lore = config.lore
        )
    }

    private fun validateFilter(filter: String) {
        if (filter.startsWith("team:")) return
        throw RuntimeException("Unknown shop filter: $filter")
    }
}
