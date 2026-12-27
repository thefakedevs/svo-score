package ru.lavafrai.svogame.score.economy

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.component.ItemLore
import net.minecraft.nbt.TagParser
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import ru.lavafrai.svogame.gameMod.shared.api.SvoTeamResolver
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.fml.loading.FMLPaths
import net.minecraft.core.registries.BuiltInRegistries
import ru.lavafrai.svogame.score.items.ShopItemData
import org.slf4j.LoggerFactory
import ru.lavafrai.svogame.score.misc.SvoShopFormatter
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.NoopSvoShopKitGateway
import ru.lavafrai.svogame.score.shop.SvoShopCatalogProvider
import ru.lavafrai.svogame.score.shop.SvoShopKitGateway
import ru.lavafrai.svogame.score.shop.S3KitDefinition
import ru.lavafrai.svogame.score.shop.S3KitItem
import ru.lavafrai.svogame.score.shop.S3KitSlot
import ru.lavafrai.svogame.score.shop.S3KitStorageService

object ShopConfigManager {
    private val logger = LoggerFactory.getLogger(ShopConfigManager::class.java)
    private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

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
        // Catalog providers may do network I/O. Mode providers and the scoreboard are server-thread only.
        return withContext(player.server.asCoroutineDispatcher()) {
            visibleTabs(player, sourceTabs)
        }
    }

    private fun visibleTabs(player: ServerPlayer, tabs: List<ShopTab>): List<ShopTab> {
        val side = SvoTeamResolver.resolve(player).teamId
        return tabs
            .filter { tab -> matchesFilters(side, tab.filters) }
            .mapNotNull { tab ->
                val visibleProducts = tab.products.filter { product ->
                    matchesFilters(side, product.filters) && isVisibleForPlayer(player, product)
                }
                if (visibleProducts.isEmpty()) null else tab.copy(products = visibleProducts)
            }
    }

    private fun shouldUseFallbackProvider(): Boolean {
        return fileProvider.rawTabs().isEmpty() && !BackendInventoryService.isEnabled()
    }

    var catalogRevision: Long = 0L
        private set

    fun load(server: net.minecraft.server.MinecraftServer? = null, sourceMode: String? = null) {
        fileProvider.load(server, sourceMode)
        catalogRevision++
    }

    fun reload(server: net.minecraft.server.MinecraftServer? = null, sourceMode: String? = null): String? {
        return try {
            load(server, sourceMode)
            null
        } catch (error: Exception) {
            logger.error("Failed to reload SvoShop config", error)
            error.message ?: error.javaClass.simpleName
        }
    }

    fun checkFilters(player: ServerPlayer, filters: List<String>): Boolean =
        filters.isEmpty() || matchesFilters(SvoTeamResolver.resolve(player).teamId, filters)

    private fun matchesFilters(side: String?, filters: List<String>): Boolean = filters.all { filter ->
        if (side == null || !filter.startsWith("team:")) return@all false
        val pattern = filter.removePrefix("team:")
        if (pattern.endsWith("*")) side.startsWith(pattern.dropLast(1)) else side == pattern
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
                        worldLocation = ResourceLocation.parse(platform.world),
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
                targetFile.absolutePath,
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
        val icon = try {
            val item = requireNotNull(itemById(config.icon)) { "Unknown tab icon ${config.icon}" }
            ItemStack(item).also { applyOptionalNbt(it, config.iconNbt) }
        } catch (error: Exception) {
            logger.warn("Invalid icon for shop tab {}", config.id, error)
            ItemStack(Items.BARRIER)
        }
        return ShopTab(
            id = config.id,
            icon = icon,
            name = Component.literal(config.name),
            filters = config.filters.orEmpty(),
            products = config.products.orEmpty().mapNotNull { product ->
                runCatching { parseProduct(config, product) }.onFailure { error ->
                    logger.warn("Skipping invalid product {} in tab {}", product.id ?: product.item, config.id, error)
                }.getOrNull()
            },
            placement = parseTabPlacement(config.placement),
        )
    }

    private fun parseTabPlacement(raw: String?): ShopTabPlacement {
        return when (raw?.trim()?.lowercase()) {
            "right", "side" -> ShopTabPlacement.RIGHT
            else -> ShopTabPlacement.TOP
        }
    }

    private fun parseProduct(tab: ShopTabConfig, config: ShopProductConfig): ShopProduct? {
        require(config.price >= 0) { "Negative shop price" }
        if (config.oncePerLife) {
            require(!config.id.isNullOrBlank()) { "A oncePerLife product needs a stable id" }
            require(config.type in setOf("item", "kit", "s3kit")) { "oncePerLife is only supported for items and kits" }
        }
        val productId = config.id ?: "${tab.id}:${config.type}:${config.item ?: config.entityType ?: config.kitId ?: "entry"}"
        val product = when (config.type) {
            "item" -> parseItemProduct(productId, config)
            "entity" -> parseEntityProduct(productId, config)
            "kit" -> if (config.items == null) parseKitProduct(productId, config)
                     else parsePaidKit(productId, config, localKit(config))
            "s3kit" -> parsePaidKit(productId, config, null)
            else -> error("Unknown shop product type: ${config.type}")
        } ?: return null
        val showItemTooltip = config.showItemTooltip ?: tab.showItemTooltip
            ?: (product is ShopProduct.ItemProduct || product is ShopProduct.EntityProduct)
        // Only the display stack travels in the menu snapshot. Keep the granted item untouched.
        if (!showItemTooltip) product.display.icon.set(DataComponents.HIDE_ADDITIONAL_TOOLTIP, net.minecraft.util.Unit.INSTANCE)
        return product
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
            oncePerLife = config.oncePerLife,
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
            entityType = ResourceLocation.parse(entityType),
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
            oncePerLife = config.oncePerLife,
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

    private fun localKit(config: ShopProductConfig): S3KitDefinition {
        val id = requireNotNull(config.kitId ?: config.id) { "A kit needs kitId or id" }
        require(id.isNotBlank())
        val items = config.items.orEmpty().map { entry ->
            S3KitItem(S3KitSlot.parse(entry.slot), entry.item, entry.count ?: 1, entry.nbt)
        }
        val kit = S3KitDefinition(id, config.displayName ?: id, items)
        S3KitStorageService.validateKit(kit)
        return kit
    }

    private fun parsePaidKit(productId: String, config: ShopProductConfig, definition: S3KitDefinition?): ShopProduct.PaidKitProduct {
        val kitId = definition?.id ?: config.kitId ?: error("S3 kit product must define kitId")

        val displayItem = itemById(config.displayItem ?: "minecraft:chest") ?: Items.CHEST
        val displayStack = ItemStack(displayItem, normalizedCount(config.displayCount))
        applyOptionalNbt(displayStack, resolveDisplayNbt(config))
        applyPresentation(
            stack = displayStack,
            displayName = config.displayName ?: kitId,
            lore = effectiveDisplayLore(config),
        )
        injectPriceLore(displayStack, config.price)

        return ShopProduct.PaidKitProduct(
            id = productId,
            oncePerLife = config.oncePerLife,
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
            definition = definition,
        )
    }

    private fun itemById(itemId: String) = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(itemId)).orElse(null)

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
        return extractDisplayNbt(config.item, config.grantNbt ?: config.nbt)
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
        ShopItemData.apply(stack, tag)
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
        if (displayName != null) stack.set(DataComponents.CUSTOM_NAME, Component.literal(displayName))
        if (!lore.isNullOrEmpty()) stack.set(DataComponents.LORE, ItemLore(lore.map(Component::literal)))
    }

    private fun injectPriceLore(stack: ItemStack, price: Int) {
        val lines = stack.get(DataComponents.LORE)?.lines().orEmpty().toMutableList()
        if (lines.isNotEmpty()) lines.add(Component.empty())
        lines.add(Component.translatable("gui.svoshop.shop.price", SvoShopFormatter.formatPrice(price.toLong()))
            .withStyle(ChatFormatting.GOLD))
        stack.set(DataComponents.LORE, ItemLore(lines))
    }
}
