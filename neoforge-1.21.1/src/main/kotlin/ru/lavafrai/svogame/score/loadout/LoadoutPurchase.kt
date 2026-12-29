package ru.lavafrai.svogame.score.loadout

import com.mojang.datafixers.util.Pair
import com.mojang.logging.LogUtils
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.items.ItemHandlerHelper
import net.neoforged.neoforge.items.ItemStackHandler
import ru.lavafrai.svogame.score.economy.BalanceChangeContext
import ru.lavafrai.svogame.score.economy.LifePurchaseLimits
import ru.lavafrai.svogame.score.economy.PlayerBalanceManager
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import java.util.UUID

/** Simulate the entire basket before reserving any money. A repeat never drops overflow at spawn. */
internal object LoadoutPurchase {
    private val logger = LogUtils.getLogger()

    fun buy(player: ServerPlayer, order: LoadoutOrder): ShopTransactionResult {
        if (order.offer.status == LoadoutStatus.CLAIMED) return ShopTransactionResult.GenericFailure(LifePurchaseLimits.CLAIMED)
        if (order.offer.status != LoadoutStatus.READY || order.products.isEmpty()) return ShopTransactionResult.KitUnavailable
        val wallet = PlayerBalanceManager.get(player.serverLevel())
        val price = order.offer.price
        if (!order.offer.affordable(wallet.getBalance(player.uuid))) return ShopTransactionResult.NotEnoughMoney
        val plan = Delivery(player)
        if (!plan.prepare(order.stacks)) return ShopTransactionResult.NoSpace
        return LifePurchaseLimits.purchaseAll(player, order.products) {
            val context = BalanceChangeContext(
                reason = "shop_purchase", actorId = player.stringUUID, transactionId = UUID.randomUUID().toString(),
                metadata = mapOf("productType" to "loadout", "productId" to "loadout",
                    "price" to price.toString(), "orders" to order.products.size.toString()),
            )
            if (price > 0 && !wallet.removeBalance(player.uuid, price, context)) {
                return@purchaseAll ShopTransactionResult.NotEnoughMoney
            }
            try {
                plan.commit()
            } catch (error: Exception) {
                logger.error("Could not deliver loadout to {}", player.uuid, error)
                if (price > 0) wallet.addBalance(player.uuid, price, context.copy(reason = "shop_refund"))
                return@purchaseAll ShopTransactionResult.KitUnavailable
            }
            LoadoutHistory.record(player, order.lines)
            ShopTransactionResult.Success
        }
    }

    private class Delivery(val player: ServerPlayer) {
        private val items = player.inventory.items
        private val original = items.map { it.copy() }
        private val inventory = ItemStackHandler(items.size)
        private val equipment = linkedMapOf<EquipmentSlot, ItemStack>()

        fun prepare(stacks: List<LoadoutStack>): Boolean {
            original.forEachIndexed { index, item -> inventory.setStackInSlot(index, item.copy()) }
            val extra = mutableListOf<ItemStack>()
            fun reserve(index: Int, stack: ItemStack) {
                if (inventory.getStackInSlot(index).isEmpty) inventory.setStackInSlot(index, stack)
                else extra += stack
            }
            // Reserve saved positions before packing loose purchases and displaced stacks.
            for ((slot, item) in stacks) {
                val stack = item.copy()
                when {
                    slot == null -> extra += stack
                    slot in items.indices -> reserve(slot, stack)
                    else -> {
                        val target = equipmentAt(slot) ?: return false
                        if (player.getItemBySlot(target).isEmpty && target !in equipment) equipment[target] = stack
                        else extra += stack
                    }
                }
            }
            return extra.all { ItemHandlerHelper.insertItemStacked(inventory, it, false).isEmpty }
        }

        fun commit() {
            // Money event listeners may have touched the inventory since the simulation.
            check(items.indices.all { ItemStack.matches(items[it], original[it]) })
            check(equipment.keys.all { player.getItemBySlot(it).isEmpty })
            val changes = items.indices.filterNot { ItemStack.matches(items[it], inventory.getStackInSlot(it)) }
            try {
                changes.forEach { items[it] = inventory.getStackInSlot(it) }
                for ((slot, stack) in equipment) player.setItemSlot(slot, stack)
                player.inventory.setChanged()
            } catch (error: Exception) {
                changes.forEach { items[it] = original[it] }
                for ((slot, stack) in equipment) {
                    if (player.getItemBySlot(slot) === stack) player.setItemSlot(slot, ItemStack.EMPTY)
                }
                player.inventory.setChanged()
                throw error
            }
            runCatching {
                if (equipment.isNotEmpty()) player.connection.send(ClientboundSetEquipmentPacket(
                    player.id, equipment.map { (slot, stack) -> Pair.of(slot, stack.copy()) }
                ))
                player.inventoryMenu.broadcastChanges()
                player.containerMenu.broadcastChanges()
            }.onFailure { logger.warn("Loadout delivered, inventory sync failed for {}", player.uuid, it) }
        }
    }
}
