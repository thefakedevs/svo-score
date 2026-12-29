package ru.lavafrai.svogame.score.economy

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Player
import ru.lavafrai.svogame.score.gui.ShopTransactionResult

/** Per-player state survives reconnects and the End return. Only a death respawn clears it. */
internal object LifePurchaseLimits {
    private const val KEY = "svoshop:claimed_this_life"
    const val CLAIMED = "gui.svoshop.shop.transaction.once_per_life"

    fun claimed(player: ServerPlayer, product: ShopProduct): Boolean =
        product.oncePerLife && player.persistentData.getCompound(Player.PERSISTED_NBT_TAG)
            .getCompound(KEY).getBoolean(product.id)

    fun reset(player: ServerPlayer) {
        player.persistentData.getCompound(Player.PERSISTED_NBT_TAG).remove(KEY)
    }

    /** Called on the server thread, at delivery time for asynchronously loaded kits. */
    fun purchase(player: ServerPlayer, product: ShopProduct, grant: () -> ShopTransactionResult): ShopTransactionResult =
        purchaseAll(player, listOf(product), grant)

    fun purchaseAll(player: ServerPlayer, products: List<ShopProduct>, grant: () -> ShopTransactionResult): ShopTransactionResult {
        val limited = products.filter { it.oncePerLife }.map { it.id }
        if (limited.isEmpty()) return grant()
        if (!player.isAlive || player.isRemoved) return ShopTransactionResult.PermissionDenied
        val data = player.persistentData
        val persisted = data.getCompound(Player.PERSISTED_NBT_TAG)
        val claims = persisted.getCompound(KEY)
        if (limited.distinct().size != limited.size || limited.any { claims.getBoolean(it) })
            return ShopTransactionResult.GenericFailure(CLAIMED)

        // Reserve before granting so a nested inventory callback cannot claim the same offer twice.
        limited.forEach { claims.putBoolean(it, true) }
        persisted.put(KEY, claims)
        data.put(Player.PERSISTED_NBT_TAG, persisted)
        var delivered = false
        try {
            val result = grant()
            delivered = result == ShopTransactionResult.Success || result is ShopTransactionResult.KitStoredForLater
            return result
        } finally {
            if (!delivered) {
                limited.forEach { claims.remove(it) }
                if (claims.isEmpty) persisted.remove(KEY)
            }
        }
    }
}
