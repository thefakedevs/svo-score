package ru.lavafrai.svogame.score.economy

import com.mojang.logging.LogUtils
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import ru.lavafrai.svogame.score.shop.SvoShopKitGateway

object ShopTransactionService {
    private val logger = LogUtils.getLogger()

    fun canInteract(player: ServerPlayer, product: ShopProduct): Boolean {
        return ShopConfigManager.checkFilters(player, product.filters)
    }

    fun processTransaction(player: ServerPlayer, product: ShopProduct, level: ServerLevel): ShopTransactionResult {
        if (!canInteract(player, product)) {
            return ShopTransactionResult.PermissionDenied
        }

        return when (product) {
            is ShopProduct.ItemProduct -> processItemPurchase(player, product, level)
            is ShopProduct.EntityProduct -> processEntityPurchase(player, product, level)
            is ShopProduct.KitProduct -> processKitClaim(player, product)
            is ShopProduct.S3KitProduct -> processS3KitPurchase(player, product, level)
        }
    }

    private fun processItemPurchase(
        player: ServerPlayer,
        product: ShopProduct.ItemProduct,
        level: ServerLevel,
    ): ShopTransactionResult {
        val balanceManager = PlayerBalanceManager.get(level)
        if (!balanceManager.removeBalance(player.uuid, product.price)) {
            return ShopTransactionResult.NotEnoughMoney
        }

        val grantStack = product.grantItemStack.copy()
        val inserted = player.inventory.add(grantStack)
        if (!inserted || !grantStack.isEmpty) {
            balanceManager.addBalance(player.uuid, product.price)
            return ShopTransactionResult.NoSpace
        }

        return ShopTransactionResult.Success
    }

    private fun processEntityPurchase(
        player: ServerPlayer,
        product: ShopProduct.EntityProduct,
        level: ServerLevel,
    ): ShopTransactionResult {
        val balanceManager = PlayerBalanceManager.get(level)
        if (!balanceManager.removeBalance(player.uuid, product.price)) {
            return ShopTransactionResult.NotEnoughMoney
        }

        val platformResult = SpawnPlatformManager.getNextAvailablePlatform(product.spawnCategories, level.server)
        when (platformResult) {
            is SpawnPlatformResult.Available -> {
                val entityType = ForgeRegistries.ENTITY_TYPES.getValue(product.entityType)
                val entity = entityType?.create(platformResult.level)
                if (entity == null) {
                    balanceManager.addBalance(player.uuid, product.price)
                    return ShopTransactionResult.EntitySpawnFailed
                }

                if (product.nbt != null) {
                    entity.load(product.nbt)
                }

                entity.moveTo(
                    platformResult.platform.x,
                    platformResult.platform.y,
                    platformResult.platform.z,
                    platformResult.platform.yaw,
                    0.0f,
                )

                if (!platformResult.level.addFreshEntity(entity)) {
                    balanceManager.addBalance(player.uuid, product.price)
                    return ShopTransactionResult.EntitySpawnFailed
                }

                return ShopTransactionResult.EntitySpawned(
                    platformName = platformResult.platform.name,
                    entityName = entity.displayName.string,
                )
            }

            is SpawnPlatformResult.AllOccupied -> {
                balanceManager.addBalance(player.uuid, product.price)
                return ShopTransactionResult.SpawnPlatformOccupied(platformResult.categories)
            }

            is SpawnPlatformResult.NoPlatforms -> {
                balanceManager.addBalance(player.uuid, product.price)
                return ShopTransactionResult.NoSpawnPlatforms(platformResult.categories)
            }

            is SpawnPlatformResult.WorldNotLoaded -> {
                balanceManager.addBalance(player.uuid, product.price)
                return ShopTransactionResult.WorldNotLoaded
            }
        }
    }

    private fun processKitClaim(player: ServerPlayer, product: ShopProduct.KitProduct): ShopTransactionResult {
        return when (val result = ShopConfigManager.kitGateway.claimKit(player, product.kitId)) {
            SvoShopKitGateway.KitClaimResult.Success -> ShopTransactionResult.Success
            SvoShopKitGateway.KitClaimResult.Unavailable -> ShopTransactionResult.KitUnavailable
            is SvoShopKitGateway.KitClaimResult.DeliveryOverflow -> {
                ShopTransactionResult.KitStoredForLater(result.leftovers.sumOf { it.count })
            }
            is SvoShopKitGateway.KitClaimResult.Error -> ShopTransactionResult.GenericFailure(result.message)
        }
    }

    private fun processS3KitPurchase(
        player: ServerPlayer,
        product: ShopProduct.S3KitProduct,
        level: ServerLevel,
    ): ShopTransactionResult {
        val balanceManager = PlayerBalanceManager.get(level)
        if (!balanceManager.removeBalance(player.uuid, product.price)) {
            return ShopTransactionResult.NotEnoughMoney
        }

        val deliveryResult = S3KitStorageService.loadKitIntoPlayer(player, product.kitId)
        if (deliveryResult.isFailure) {
            balanceManager.addBalance(player.uuid, product.price)
            val error = deliveryResult.exceptionOrNull()
            logger.error(
                "Failed to deliver S3 kit '{}' to player '{}' ({})",
                product.kitId,
                player.scoreboardName,
                player.uuid,
                error
            )
            return ShopTransactionResult.GenericFailure("Не удалось подключиться к серверу")
        }

        val deliverySummary = deliveryResult.getOrThrow()
        if (deliverySummary.droppedItems > 0) {
            player.sendSystemMessage(
                net.minecraft.network.chat.Component.literal(
                    "S3 kit '${product.kitId}' overflowed: ${deliverySummary.droppedItems} items were dropped nearby."
                )
            )
        }
        return ShopTransactionResult.Success
    }
}
