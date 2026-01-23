package ru.lavafrai.svogame.score.economy

import net.minecraft.ChatFormatting
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.gui.ShopTransactionResult

/**
 * Сервис для обработки транзакций покупок в магазине.
 * Отвечает за проверку прав, обработку транзакций и форматирование предметов.
 */
object ShopTransactionService {
    
    /**
     * Проверяет, может ли игрок купить продукт
     * @param player Игрок, совершающий покупку
     * @param product Продукт для покупки
     * @return true если игрок может купить продукт, false иначе
     */
    fun canPurchase(player: Player, product: ShopProduct): Boolean {
        if (product.filters.isNotEmpty()) {
            if (!ShopConfigManager.checkFilters(player, product.filters)) {
                return false
            }
        }
        return true
    }
    
    /**
     * Проверяет, может ли игрок купить предмет (legacy метод для обратной совместимости)
     * @param player Игрок, совершающий покупку
     * @param item Предмет для покупки (с NBT-тегами магазина)
     * @return true если игрок может купить предмет, false иначе
     */
    fun canPurchase(player: Player, item: ItemStack): Boolean {
        val tag = item.tag
        if (tag != null && tag.contains("svo_shop_filters", 9)) {
            val filtersList = tag.getList("svo_shop_filters", 8)
            if (filtersList.isNotEmpty()) {
                val filters = filtersList.map { it.asString }
                if (!ShopConfigManager.checkFilters(player, filters)) return false
            }
        }
        return true
    }
    
    /**
     * Обрабатывает транзакцию покупки продукта
     * @param player Игрок, совершающий покупку
     * @param product Продукт для покупки
     * @param level ServerLevel для доступа к PlayerBalanceManager и миру
     * @return Результат транзакции
     */
    fun processTransaction(
        player: Player,
        product: ShopProduct,
        level: ServerLevel
    ): ShopTransactionResult {
        // Проверка прав
        if (!canPurchase(player, product)) {
            return ShopTransactionResult.PERMISSION_DENIED
        }
        
        // Проверка баланса
        val moneyManager = PlayerBalanceManager.get(level)
        if (moneyManager.getBalance(player.uuid) < product.price) {
            return ShopTransactionResult.NOT_ENOUGH_MONEY
        }
        
        // Обработка в зависимости от типа продукта
        return when (product) {
            is ShopProduct.ItemProduct -> processItemPurchase(player, product, moneyManager)
            is ShopProduct.EntityProduct -> processEntityPurchase(player, product, level, moneyManager)
        }
    }
    
    /**
     * Обрабатывает покупку предмета
     * @param player Игрок, совершающий покупку
     * @param product Продукт типа ItemProduct
     * @param moneyManager Менеджер баланса для списания средств
     * @return Результат транзакции
     */
    private fun processItemPurchase(
        player: Player,
        product: ShopProduct.ItemProduct,
        moneyManager: PlayerBalanceManager
    ): ShopTransactionResult {
        val boughtItem = product.itemStack.copy()
        val originalCount = boughtItem.count
        
        // Удаление служебных тегов
        val tag = boughtItem.tag
        if (tag != null) {
            tag.remove("price")
            tag.remove("svo_shop_filters")
            tag.remove("svo_shop_product_type")
            
            // Удаление строки с ценой из lore
            if (tag.contains("display", 10)) {
                val display = tag.getCompound("display")
                if (display.contains("Lore", 9)) {
                    val lore = display.getList("Lore", 8)
                    if (lore.isNotEmpty()) {
                        lore.removeAt(lore.size - 1)
                    }
                }
            }
        }
        
        player.inventory.add(boughtItem)
        
        if (boughtItem.count > 0) {
            if (boughtItem.count < originalCount) {
                val addedCount = originalCount - boughtItem.count
                val itemToRemove = boughtItem.copy()
                itemToRemove.count = addedCount
                player.inventory.removeItem(itemToRemove)
            }
            return ShopTransactionResult.NO_SPACE
        }
        
        moneyManager.removeBalance(player.uuid, product.price)
        return ShopTransactionResult.SUCCESS
    }
    
    /**
     * Обрабатывает покупку сущности
     * @param player Игрок, совершающий покупку
     * @param product Продукт типа EntityProduct
     * @param level ServerLevel для создания сущности
     * @param moneyManager Менеджер баланса для списания средств
     * @return Результат транзакции
     */
    private fun processEntityPurchase(
        player: Player,
        product: ShopProduct.EntityProduct,
        level: ServerLevel,
        moneyManager: PlayerBalanceManager
    ): ShopTransactionResult {
        // Получение свободной платформы
        val platformResult = SpawnPlatformManager.getNextAvailablePlatform(
            product.spawnCategories,
            level.server
        )
        
        return when (platformResult) {
            is SpawnPlatformResult.Available -> {
                // Создание сущности
                val entityType = ForgeRegistries.ENTITY_TYPES.getValue(product.entityType)
                if (entityType == null) {
                    return ShopTransactionResult.ENTITY_SPAWN_FAILED
                }
                
                val entity = entityType.create(platformResult.level)
                if (entity == null) {
                    return ShopTransactionResult.ENTITY_SPAWN_FAILED
                }
                
                // Применение NBT (до установки позиции, чтобы NBT не перезаписал позицию)
                if (product.nbt != null) {
                    entity.load(product.nbt)
                }
                
                // Установка позиции (после загрузки NBT, чтобы гарантировать правильную позицию)
                entity.setPos(
                    platformResult.platform.x,
                    platformResult.platform.y,
                    platformResult.platform.z
                )
                
                // Добавление в мир
                if (!platformResult.level.addFreshEntity(entity)) {
                    return ShopTransactionResult.ENTITY_SPAWN_FAILED
                }
                
                // Списание баланса
                moneyManager.removeBalance(player.uuid, product.price)
                
                ShopTransactionResult.EntitySpawned(
                    platformName = platformResult.platform.name,
                    entityName = entity.displayName.string
                )
            }
            is SpawnPlatformResult.AllOccupied -> {
                ShopTransactionResult.SPAWN_PLATFORM_OCCUPIED(platformResult.categories)
            }
            is SpawnPlatformResult.NoPlatforms -> {
                ShopTransactionResult.NO_SPAWN_PLATFORMS(platformResult.categories)
            }
            is SpawnPlatformResult.WorldNotLoaded -> {
                ShopTransactionResult.WORLD_NOT_LOADED
            }
        }
    }
    
    /**
     * Обрабатывает транзакцию покупки (legacy метод для обратной совместимости)
     * @param player Игрок, совершающий покупку
     * @param item Предмет для покупки (с NBT-тегами магазина)
     * @param level ServerLevel для доступа к PlayerBalanceManager
     * @return Результат транзакции
     */
    fun processTransaction(
        player: Player,
        item: ItemStack,
        level: ServerLevel
    ): ShopTransactionResult {
        // Проверка прав на покупку
        if (!canPurchase(player, item)) {
            return ShopTransactionResult.PERMISSION_DENIED
        }

        // Извлечение цены
        val price = item.tag?.getInt("price") ?: 0

        // Получение менеджера баланса
        val moneyManager = PlayerBalanceManager.get(level)

        // Проверка достаточности баланса
        if (moneyManager.getBalance(player.uuid) < price) {
            return ShopTransactionResult.NOT_ENOUGH_MONEY
        }

        // Создание копии предмета для покупки
        val boughtItem = item.copy()
        val originalCount = boughtItem.count
        val tag = boughtItem.tag
        if (tag != null) {
            // Удаление служебных NBT-тегов
            tag.remove("price")
            tag.remove("svo_shop_filters")

            // Удаление строки с ценой из lore
            if (tag.contains("display", 10)) {
                val display = tag.getCompound("display")
                if (display.contains("Lore", 9)) {
                    val lore = display.getList("Lore", 8)
                    if (lore.isNotEmpty()) {
                        lore.removeAt(lore.size - 1)
                    }
                }
            }
        }

        // КРИТИЧНО: inventory.add() изменяет boughtItem.count если предмет был частично добавлен
        // Если весь стак был добавлен, count станет 0
        // Если ничего не было добавлено, count останется прежним
        // Если частично добавлен, count уменьшится
        player.inventory.add(boughtItem)
        
        // Проверяем, был ли предмет полностью добавлен
        if (boughtItem.count > 0) {
            // Предмет не был полностью добавлен - инвентарь полон или частично полон
            // Нужно удалить то, что было добавлено (если что-то было добавлено)
            if (boughtItem.count < originalCount) {
                // Частично добавлен - нужно удалить добавленное
                val addedCount = originalCount - boughtItem.count
                val itemToRemove = boughtItem.copy()
                itemToRemove.count = addedCount
                player.inventory.removeItem(itemToRemove)
            }
            return ShopTransactionResult.NO_SPACE
        }

        // Предмет был полностью добавлен (count == 0), теперь списываем баланс
        moneyManager.removeBalance(player.uuid, price)
        return ShopTransactionResult.SUCCESS
    }
    
    /**
     * Форматирует продукт для отображения в магазине
     * @param product Продукт для форматирования
     * @return Отформатированный ItemStack с ценой и lore
     */
    fun formatTradeProduct(product: ShopProduct): ItemStack {
        val displayStack = when (product) {
            is ShopProduct.ItemProduct -> product.itemStack.copy()
            is ShopProduct.EntityProduct -> product.displayItem.copy()
        }
        
        val tag = displayStack.orCreateTag
        tag.putInt("price", product.price)
        
        // Добавление типа продукта для правильного декодирования на клиенте
        when (product) {
            is ShopProduct.ItemProduct -> tag.putString("svo_shop_product_type", "item")
            is ShopProduct.EntityProduct -> {
                tag.putString("svo_shop_product_type", "entity")
                tag.putString("svo_shop_entity_type", product.entityType.toString())
                // Сохраняем категории спавна
                val categoriesList = ListTag()
                product.spawnCategories.forEach {
                    categoriesList.add(StringTag.valueOf(it))
                }
                tag.put("svo_shop_spawn_categories", categoriesList)
                // Сохраняем NBT сущности если есть
                if (product.nbt != null) {
                    tag.put("svo_shop_entity_nbt", product.nbt)
                }
            }
        }
        
        // Добавление пользовательского lore из конфигурации
        if (product.lore.isNotEmpty()) {
            val display = if (tag.contains("display", 10)) {
                tag.getCompound("display")
            } else {
                val d = CompoundTag()
                tag.put("display", d)
                d
            }
            
            val loreList = if (display.contains("Lore", 9)) {
                display.getList("Lore", 8)
            } else {
                val newLore = ListTag()
                display.put("Lore", newLore)
                newLore
            }
            
            product.lore.forEach {
                loreList.add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(it))))
            }
        }
        
        // Добавление строки с ценой
        val display = if (tag.contains("display", 10)) {
            tag.getCompound("display")
        } else {
            val d = CompoundTag()
            tag.put("display", d)
            d
        }
        
        val loreList = if (display.contains("Lore", 9)) {
            display.getList("Lore", 8)
        } else {
            val newLore = ListTag()
            display.put("Lore", newLore)
            newLore
        }
        
        loreList.add(StringTag.valueOf(
            Component.Serializer.toJson(
                Component.translatable("gui.score.shop.price", product.price)
                    .withStyle(ChatFormatting.GOLD)
            )
        ))
        
        // Добавление фильтров
        if (product.filters.isNotEmpty()) {
            val filtersList = ListTag()
            product.filters.forEach {
                filtersList.add(StringTag.valueOf(it))
            }
            tag.put("svo_shop_filters", filtersList)
        }
        
        return displayStack
    }
    
    /**
     * Форматирует предмет для отображения в магазине
     * @param item Базовый предмет
     * @param count Количество предметов
     * @param price Цена предмета
     * @return Отформатированный предмет с ценой в lore
     */
    fun formatTradeItem(item: Item, count: Int, price: Int): ItemStack {
        val stack = ItemStack(item, count)
        return formatTradeItem(stack, price)
    }
    
    /**
     * Форматирует существующий предмет для отображения в магазине
     * @param stack Существующий ItemStack (может содержать NBT и lore)
     * @param price Цена предмета
     * @return Тот же ItemStack с добавленной ценой в NBT и lore
     */
    fun formatTradeItem(stack: ItemStack, price: Int): ItemStack {
        val tag = stack.orCreateTag
        tag.putInt("price", price)

        val display = if (tag.contains("display", 10)) tag.getCompound("display") else {
            val d = CompoundTag()
            tag.put("display", d)
            d
        }

        val loreList = if (display.contains("Lore", 9)) {
            display.getList("Lore", 8)
        } else {
            val newLore = ListTag()
            display.put("Lore", newLore)
            newLore
        }
        
        loreList.add(StringTag.valueOf(Component.Serializer.toJson(Component.translatable("gui.score.shop.price", price).withStyle(ChatFormatting.GOLD))))

        return stack
    }
}
