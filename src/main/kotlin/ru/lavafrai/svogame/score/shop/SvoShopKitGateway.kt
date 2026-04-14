package ru.lavafrai.svogame.score.shop

import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack

interface SvoShopKitGateway {
    fun hasKit(player: ServerPlayer, kitId: String): Boolean

    fun claimKit(player: ServerPlayer, kitId: String): KitClaimResult

    sealed class KitClaimResult {
        object Success : KitClaimResult()
        object Unavailable : KitClaimResult()
        data class DeliveryOverflow(val leftovers: List<ItemStack>) : KitClaimResult()
        data class Error(val message: String) : KitClaimResult()
    }
}

object NoopSvoShopKitGateway : SvoShopKitGateway {
    override fun hasKit(player: ServerPlayer, kitId: String): Boolean = false

    override fun claimKit(player: ServerPlayer, kitId: String): SvoShopKitGateway.KitClaimResult {
        return SvoShopKitGateway.KitClaimResult.Unavailable
    }
}
