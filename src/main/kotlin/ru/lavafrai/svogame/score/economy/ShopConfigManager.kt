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
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraftforge.fml.loading.FMLPaths
import net.minecraftforge.registries.ForgeRegistries
import org.slf4j.LoggerFactory
import ru.lavafrai.svogame.score.misc.SvoShopFormatter
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.NoopSvoShopKitGateway
import ru.lavafrai.svogame.score.shop.SvoShopCatalogProvider
import ru.lavafrai.svogame.score.shop.SvoShopKitGateway

object ShopConfigManager {
    private val logger = LoggerFactory.getLogger(ShopConfigManager::class.java)
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()
    private val configFile = FMLPaths.CONFIGDIR.get().resolve("svoshop.json").toFile()

    var kitGateway: SvoShopKitGateway = NoopSvoShopKitGateway

    private val fileProvider = FileCatalogProvider
    private val fallbackProvider = DemoCatalogProvider
    private val providers = linkedSetOf<SvoShopCatalogProvider>(fileProvider)

    fun registerProvider(provider: SvoShopCatalogProvider) {
        providers += provider
    }

    fun getConfiguredTabs(): List<ShopTab> {
        val configuredTabs = providers.flatMap { provider ->
            when (provider) {
                is FileCatalogProvider -> provider.rawTabs()
                else -> emptyList()
            }
        }
        return if (configuredTabs.isNotEmpty()) configuredTabs else fallbackProvider.rawTabs()
    }

    suspend fun getTabs(player: ServerPlayer): List<ShopTab> {
        val providedTabs = providers.flatMap { it.getTabs(player) }
        val sourceTabs = if (providedTabs.isNotEmpty() || !shouldUseFallbackProvider()) {
            providedTabs
        } else {
            fallbackProvider.getTabs(player)
        }
        return sourceTabs
            .filter { tab -> checkFilters(player, tab.filters) }
            .mapNotNull { tab ->
                val visibleProducts = tab.products.filter { product ->
                    checkFilters(player, product.filters) && isVisibleForPlayer(player, product)
                }
                if (visibleProducts.isEmpty()) null else tab.copy(products = visibleProducts)
            }
    }

    private fun shouldUseFallbackProvider(): Boolean {
        return fileProvider.rawTabs().isEmpty() && !BackendInventoryService.isEnabled()
    }

    fun load(server: net.minecraft.server.MinecraftServer? = null, sourceMode: String? = null) {
        fileProvider.load(server, sourceMode)
    }

    fun reload(server: net.minecraft.server.MinecraftServer? = null, sourceMode: String? = null): String? {
        return try {
            fileProvider.load(server, sourceMode)
            null
        } catch (error: Exception) {
            logger.error("Failed to reload SvoShop config", error)
            error.message ?: error.javaClass.simpleName
        }
    }

    fun checkFilters(player: Player, filters: List<String>): Boolean {
        if (filters.isEmpty()) {
            return true
        }
        return filters.all { filter -> matchesFilter(player, filter) }
    }

    private fun matchesFilter(player: Player, filter: String): Boolean {
        return when {
            filter.startsWith("team:") -> {
                val pattern = filter.removePrefix("team:")
                val teamName = player.team?.name ?: return false
                if (pattern.endsWith("*")) teamName.startsWith(pattern.dropLast(1)) else teamName == pattern
            }
            else -> false
        }
    }

    private fun isVisibleForPlayer(player: ServerPlayer, product: ShopProduct): Boolean {
        return when (product) {
            is ShopProduct.KitProduct -> kitGateway.hasKit(player, product.kitId)
            is ShopProduct.BackendKitProduct -> product.remainingAmount > 0
            else -> true
        }
    }

    private object FileCatalogProvider : SvoShopCatalogProvider {
        private var cachedTabs: List<ShopTab> = emptyList()

        override suspend fun getTabs(player: ServerPlayer): List<ShopTab> = cachedTabs

        fun rawTabs(): List<ShopTab> = cachedTabs

        fun load(server: net.minecraft.server.MinecraftServer? = null, sourceMode: String? = null) {
            val globalFile = FMLPaths.CONFIGDIR.get().resolve("svoshop.json").toFile()
            val worldFile = if (server != null) {
                server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("svoshop.json").toFile()
            } else {
                null
            }

            val targetFile = when (sourceMode?.lowercase()) {
                "world", "local" -> {
                    if (worldFile == null || !worldFile.exists()) {
                        throw IllegalStateException("World config file does not exist")
                    }
                    worldFile
                }
                "global" -> {
                    if (!globalFile.exists()) {
                        throw IllegalStateException("Global config file does not exist")
                    }
                    globalFile
                }
                else -> {
                    if (worldFile != null && worldFile.exists()) {
                        worldFile
                    } else if (globalFile.exists()) {
                        globalFile
                    } else {
                        null
                    }
                }
            }

            if (targetFile == null || !targetFile.exists()) {
                cachedTabs = emptyList()
                SpawnPlatformManager.setPlatforms(emptyList())
                logger.info("No svoshop.json found in config directory or world directory, using fallback demo provider")
                return
            }

            val config = gson.fromJson(targetFile.readText(), ShopConfig::class.java)
            SpawnPlatformManager.setPlatforms(
                config.spawnPlatforms.orEmpty().map { platform ->
                    SpawnPlatform.create(
                        name = platform.name,
                        category = platform.category,
                        x = platform.x,
                        y = platform.y,
                        z = platform.z,
                        worldLocation = ResourceLocation(platform.world),
                        checkRadius = platform.checkRadius,
                        yaw = platform.yaw,
                    )
                }
            )

            cachedTabs = config.tabs.orEmpty().map { parseTab(it) }
            logger.info(
                "Loaded {} tabs and {} spawn platforms from {}",
                cachedTabs.size,
                config.spawnPlatforms.orEmpty().size,
                configFile.absolutePath,
            )
        }
    }

    private object DemoCatalogProvider : SvoShopCatalogProvider {
        private val tabs: List<ShopTab> by lazy {
            listOf(
                parseTab(
                    ShopTabConfig(
                        id = "demo_resources",
                        name = "Demo Resources",
                        icon = "minecraft:diamond",
                        products = listOf(
                            ShopProductConfig(
                                id = "demo_diamond",
                                type = "item",
                                item = "minecraft:diamond",
                                count = 1,
                                price = 1000,
                                displayName = "Demo Diamond",
                                displayLore = listOf(
                                    "Shown only in the shop UI",
                                    "Grant lore stays separate"
                                ),
                                grantDisplayName = "Issued Diamond",
                                grantLore = listOf("This lore belongs to the granted item"),
                            ),
                            ShopProductConfig(
                                id = "demo_gold",
                                type = "item",
                                item = "minecraft:gold_ingot",
                                count = 2,
                                price = 100,
                                displayName = "Demo Gold",
                                displayLore = listOf("Second item in the fallback shop"),
                                showDisplayCount = true,
                            ),
                        ),
                    )
                ),
                parseTab(
                    ShopTabConfig(
                        id = "demo_pagination",
                        name = "Pagination Test",
                        icon = "minecraft:book",
                        products = buildList {
                            val cycle = listOf(
                                "minecraft:stone",
                                "minecraft:oak_planks",
                                "minecraft:iron_ingot",
                                "minecraft:redstone",
                                "minecraft:lapis_lazuli",
                                "minecraft:emerald",
                            )
                            repeat(35) { index ->
                                add(
                                    ShopProductConfig(
                                        id = "pagination_$index",
                                        type = "item",
                                        item = cycle[index % cycle.size],
                                        count = (index % 4) + 1,
                                        price = 25 + index * 5,
                                        displayName = "Page Item ${index + 1}",
                                        displayLore = listOf(
                                            "Visible lore line ${index + 1}",
                                            "Use this tab to test pagination"
                                        ),
                                        grantDisplayName = "Granted Stack ${index + 1}",
                                        grantLore = listOf("Granted item lore ${index + 1}"),
                                        showDisplayCount = index % 2 == 0,
                                        displayCountText = if (index % 5 == 0) "${index + 1}" else null,
                                    )
                                )
                            }
                        },
                    )
                ),
            )
        }

        override suspend fun getTabs(player: ServerPlayer): List<ShopTab> = tabs

        fun rawTabs(): List<ShopTab> = tabs
    }

    private fun parseTab(config: ShopTabConfig): ShopTab {
        val iconItem = itemById(config.icon) ?: Items.BARRIER
        return ShopTab(
            id = config.id,
            icon = ItemStack(iconItem),
            name = Component.literal(config.name),
            filters = config.filters.orEmpty(),
            products = config.products.orEmpty().mapNotNull { parseProduct(config.id, it) },
            placement = parseTabPlacement(config.placement),
        )
    }

    private fun parseTabPlacement(raw: String?): ShopTabPlacement {
        return when (raw?.trim()?.lowercase()) {
            "right", "side" -> ShopTabPlacement.RIGHT
            else -> ShopTabPlacement.TOP
        }
    }

    private fun parseProduct(tabId: String, config: ShopProductConfig): ShopProduct? {
        val productId = config.id ?: "$tabId:${config.type}:${config.item ?: config.entityType ?: config.kitId ?: "entry"}"
        return when (config.type) {
            "item" -> parseItemProduct(productId, config)
            "entity" -> parseEntityProduct(productId, config)
            "kit" -> parseKitProduct(productId, config)
            "s3kit" -> parseS3KitProduct(productId, config)
            else -> error("Unknown shop product type: ${config.type}")
        }
    }

    private fun parseItemProduct(productId: String, config: ShopProductConfig): ShopProduct.ItemProduct? {
        val itemId = config.item ?: error("Item product must define item")
        val grantItem = itemById(itemId) ?: run {
            logger.warn("Unknown item {}", itemId)
            return null
        }
        val grantStack = ItemStack(grantItem, normalizedCount(config.count))
        applyOptionalNbt(grantStack, config.grantNbt ?: config.nbt)
        applyPresentation(
            stack = grantStack,
            displayName = config.grantDisplayName,
            lore = config.grantLore.orEmpty(),
        )

        val displayItem = itemById(config.displayItem ?: itemId) ?: grantItem
        val displayStack = ItemStack(displayItem, normalizedCount(config.displayCount))
        applyOptionalNbt(displayStack, resolveDisplayNbt(config))
        applyPresentation(
            stack = displayStack,
            displayName = config.displayName,
            lore = effectiveDisplayLore(config),
        )
        injectPriceLore(displayStack, config.price)

        return ShopProduct.ItemProduct(
            id = productId,
            display = ShopProductDisplay(
                icon = displayStack,
                title = displayStack.hoverName.copy(),
                description = effectiveDisplayLore(config).map { Component.literal(it) },
                price = config.price,
                countText = resolveDisplayCountText(config, normalizedCount(config.count)),
            ),
            grantItemStack = grantStack,
            price = config.price,
            filters = config.filters.orEmpty(),
        )
    }

    private fun parseEntityProduct(productId: String, config: ShopProductConfig): ShopProduct.EntityProduct? {
        val entityType = config.entityType ?: error("Entity product must define entityType")
        if (config.spawnCategories.orEmpty().isEmpty()) {
            error("Entity product must define spawnCategories")
        }

        val displayItem = itemById(config.displayItem ?: "minecraft:barrier") ?: Items.BARRIER
        val displayStack = ItemStack(displayItem, normalizedCount(config.displayCount))
        applyOptionalNbt(displayStack, resolveDisplayNbt(config))
        applyPresentation(
            stack = displayStack,
            displayName = config.displayName,
            lore = effectiveDisplayLore(config),
        )
        injectPriceLore(displayStack, config.price)

        return ShopProduct.EntityProduct(
            id = productId,
            display = ShopProductDisplay(
                icon = displayStack,
                title = displayStack.hoverName.copy(),
                description = effectiveDisplayLore(config).map { Component.literal(it) },
                price = config.price,
                countText = resolveDisplayCountText(config, normalizedCount(config.displayCount)),
            ),
            entityType = ResourceLocation(entityType),
            spawnCategories = config.spawnCategories.orEmpty(),
            nbt = parseTagOrNull(config.grantNbt ?: config.nbt),
            price = config.price,
            filters = config.filters.orEmpty(),
        )
    }

    private fun parseKitProduct(productId: String, config: ShopProductConfig): ShopProduct.KitProduct? {
        val kitId = config.kitId ?: error("Kit product must define kitId")
        val displayItem = itemById(config.displayItem ?: "minecraft:chest") ?: Items.CHEST
        val displayStack = ItemStack(displayItem, normalizedCount(config.displayCount))
        applyOptionalNbt(displayStack, resolveDisplayNbt(config))
        applyPresentation(
            stack = displayStack,
            displayName = config.displayName ?: kitId,
            lore = effectiveDisplayLore(config),
        )

        return ShopProduct.KitProduct(
            id = productId,
            display = ShopProductDisplay(
                icon = displayStack,
                title = displayStack.hoverName.copy(),
                description = effectiveDisplayLore(config).map { Component.literal(it) },
                price = null,
                countText = resolveDisplayCountText(config, normalizedCount(config.displayCount)),
            ),
            kitId = kitId,
            filters = config.filters.orEmpty(),
        )
    }

    private fun parseS3KitProduct(productId: String, config: ShopProductConfig): ShopProduct.S3KitProduct? {
        val kitId = config.kitId ?: error("S3 kit product must define kitId")

        val displayItem = itemById(config.displayItem ?: "minecraft:chest") ?: Items.CHEST
        val displayStack = ItemStack(displayItem, normalizedCount(config.displayCount))
        applyOptionalNbt(displayStack, resolveDisplayNbt(config))
        applyPresentation(
            stack = displayStack,
            displayName = config.displayName ?: kitId,
            lore = effectiveDisplayLore(config),
        )
        injectPriceLore(displayStack, config.price)

        return ShopProduct.S3KitProduct(
            id = productId,
            display = ShopProductDisplay(
                icon = displayStack,
                title = displayStack.hoverName.copy(),
                description = effectiveDisplayLore(config).map { Component.literal(it) },
                price = config.price,
                countText = resolveDisplayCountText(config, normalizedCount(config.displayCount)),
            ),
            kitId = kitId,
            price = config.price,
            filters = config.filters.orEmpty(),
        )
    }

    private fun itemById(itemId: String) = ForgeRegistries.ITEMS.getValue(ResourceLocation(itemId))

    private fun effectiveDisplayLore(config: ShopProductConfig): List<String> {
        val displayLore = config.displayLore.orEmpty()
        return if (displayLore.isNotEmpty()) displayLore else config.lore.orEmpty()
    }

    private fun resolveDisplayCountText(config: ShopProductConfig, fallbackCount: Int?): String? {
        config.displayCountText?.let { return it }
        return if (config.showDisplayCount && fallbackCount != null && fallbackCount > 0) {
            fallbackCount.toString()
        } else {
            null
        }
    }

    private fun resolveDisplayNbt(config: ShopProductConfig): String? {
        config.displayNbt?.takeIf { it.isNotBlank() }?.let { return it }
        return extractDisplayNbt(config.item, config.nbt)
    }

    private fun extractDisplayNbt(itemId: String?, nbtString: String?): String? {
        if (itemId == null || nbtString.isNullOrBlank()) {
            return null
        }
        return when (itemId) {
            "tacz:modern_kinetic_gun" -> extractTaggedValue(nbtString, "GunId")?.let { gunId ->
                "{GunId:\"$gunId\"}"
            }
            "tacz:ammo" -> extractTaggedValue(nbtString, "AmmoId")?.let { ammoId ->
                "{AmmoId:\"$ammoId\"}"
            }
            "tacz:attachment" -> extractTaggedValue(nbtString, "AttachmentId")?.let { attachmentId ->
                "{AttachmentId:\"$attachmentId\"}"
            }
            else -> null
        }
    }

    private fun extractTaggedValue(nbtString: String, key: String): String? {
        val regex = Regex("""$key:"([^"]+)"""")
        return regex.find(nbtString)?.groupValues?.getOrNull(1)
    }

    private fun normalizedCount(value: Int): Int {
        return if (value > 0) value else 1
    }

    private fun applyOptionalNbt(stack: ItemStack, nbtString: String?) {
        val tag = parseTagOrNull(nbtString) ?: return
        stack.tag = tag
    }

    private fun parseTagOrNull(nbtString: String?): CompoundTag? {
        if (nbtString.isNullOrBlank()) {
            return null
        }
        return try {
            TagParser.parseTag(nbtString)
        } catch (error: Exception) {
            logger.warn("Invalid NBT in SvoShop config: {}", nbtString, error)
            null
        }
    }

    private fun applyPresentation(stack: ItemStack, displayName: String?, lore: List<String>?) {
        if (displayName != null) {
            stack.setHoverName(Component.literal(displayName))
        }
        val safeLore = lore.orEmpty()
        if (safeLore.isEmpty()) {
            return
        }

        val displayTag = stack.orCreateTag.getCompound("display").also {
            stack.orCreateTag.put("display", it)
        }
        val loreTag = ListTag()
        safeLore.forEach { line ->
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(line))))
        }
        displayTag.put("Lore", loreTag)
    }

    private fun injectPriceLore(stack: ItemStack, price: Int) {
        val tag = stack.orCreateTag
        val displayTag = if (tag.contains("display", 10)) {
            tag.getCompound("display")
        } else {
            CompoundTag().also { tag.put("display", it) }
        }
        val loreTag = if (displayTag.contains("Lore", 9)) {
            displayTag.getList("Lore", 8)
        } else {
            ListTag().also { displayTag.put("Lore", it) }
        }

        if (loreTag.isNotEmpty()) {
            loreTag.add(StringTag.valueOf(Component.Serializer.toJson(Component.empty())))
        }
        loreTag.add(
            StringTag.valueOf(
                Component.Serializer.toJson(
                    Component.translatable("gui.svoshop.shop.price", SvoShopFormatter.formatPrice(price.toLong()))
                        .withStyle(ChatFormatting.GOLD)
                )
            )
        )
    }
}
