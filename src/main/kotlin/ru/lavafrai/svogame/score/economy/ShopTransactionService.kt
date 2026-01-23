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
import ru.lavafrai.svogame.score.gui.ShopTransactionResult

/**
 * Сервис для обработки транзакций покупок в магазине.
 * Отвечает за проверку прав, обработку транзакций и форматирование предметов.
 */
object ShopTransactionService {
    
    /**
     * Проверяет, может ли игрок купить предмет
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
     * Обрабатывает транзакцию покупки
     * @param player Игрок, совершающий покупку
     * @param item Предмет для покупки (с NBT-тегами магазина)
     * @param level ServerLevel для доступа к PlayerBalanceManager
     * @return Результат транзакции
     */
    fun processTransaction(player: Player, item: ItemStack, level: ServerLevel): ShopTransactionResult {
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
