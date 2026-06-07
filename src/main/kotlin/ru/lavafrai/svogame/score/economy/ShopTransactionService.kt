package ru.lavafrai.svogame.score.economy

import com.mojang.logging.LogUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.NetworkDispatchers
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import ru.lavafrai.svogame.score.shop.SvoShopKitGateway
import java.util.UUID

object ShopTransactionService {
    private val logger = LogUtils.getLogger()
    private val scope = CoroutineScope(SupervisorJob() + NetworkDispatchers.dispatcher)

    fun canInteract(player: ServerPlayer, product: ShopProduct): Boolean {
        return ShopConfigManager.checkFilters(player, product.filters)
    }

    fun processTransaction(player: ServerPlayer, product: ShopProduct, level: ServerLevel): ShopTransactionResult {
        if (!canInteract(player, product)) {
            return ShopTransactionResult.PermissionDenied
        }

        return when (product) {
            is ShopProduct.ItemProduct -> processItemPurchase(player, product, level, UUID.randomUUID().toString())
            is ShopProduct.EntityProduct -> processEntityPurchase(player, product, level, UUID.randomUUID().toString())
            is ShopProduct.KitProduct -> processKitClaim(player, product)
            is ShopProduct.S3KitProduct -> ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.backend_async_required")
            is ShopProduct.BackendKitProduct -> ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.backend_async_required")
        }
    }

    fun processTransactionAsync(
        player: ServerPlayer,
        product: ShopProduct,
        level: ServerLevel,
        onResult: (ShopTransactionResult) -> Unit,
    ) {
        if (product is ShopProduct.S3KitProduct) {
            processS3KitPurchaseAsync(player, product, level, onResult)
            return
        }
        if (product !is ShopProduct.BackendKitProduct) {
            onResult(processTransaction(player, product, level))
            return
        }
        if (!canInteract(player, product)) {
            onResult(ShopTransactionResult.PermissionDenied)
            return
        }
        if (product.remainingAmount <= 0) {
            onResult(ShopTransactionResult.KitUnavailable)
            return
        }

        scope.launch {
            val kitDefinitionResult = S3KitStorageService.loadKitDefinitionSuspending(product.kitId)
            if (kitDefinitionResult.isFailure) {
                logger.error(
                    "Failed to pre-load backend S3 kit '{}' for player '{}' ({})",
                    product.kitId,
                    player.scoreboardName,
                    player.uuid,
                    kitDefinitionResult.exceptionOrNull(),
                )
                player.server.execute {
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.failed_load_kit"))
                }
                return@launch
            }

            val consumeResult = BackendInventoryService.consumeKit(player, product.kitId)
            if (consumeResult.isFailure) {
                logger.error(
                    "Failed to consume backend kit '{}' for player '{}' ({})",
                    product.kitId,
                    player.scoreboardName,
                    player.uuid,
                    consumeResult.exceptionOrNull(),
                )
                player.server.execute {
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.failed_confirm_kit"))
                }
                return@launch
            }

            player.server.execute {
                val deliveryResult = S3KitStorageService.deliverKitDefinition(player, kitDefinitionResult.getOrThrow())
                if (deliveryResult.isFailure) {
                    scope.launch {
                        val rollback = BackendInventoryService.refundKit(player, product.kitId)
                        logger.error(
                            "Failed to deliver consumed backend kit '{}' to player '{}' ({}). Rollback success={}",
                            product.kitId,
                            player.scoreboardName,
                            player.uuid,
                            rollback.isSuccess,
                            deliveryResult.exceptionOrNull(),
                        )
                    }
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.kit_consumed_delivery_failed"))
                    return@execute
                }

                notifyDroppedItems(player, product.kitId, deliveryResult.getOrThrow().droppedItems)
                onResult(ShopTransactionResult.Success)
            }
        }
    }

    private fun processItemPurchase(
        player: ServerPlayer,
        product: ShopProduct.ItemProduct,
        level: ServerLevel,
        transactionId: String,
    ): ShopTransactionResult {
        val balanceManager = PlayerBalanceManager.get(level)
        if (!balanceManager.removeBalance(player.uuid, product.price, purchaseContext(player, product, transactionId))) {
            return ShopTransactionResult.NotEnoughMoney
        }

        val grantStack = product.grantItemStack.copy()
        val inserted = player.inventory.add(grantStack)
        if (!inserted || !grantStack.isEmpty) {
            balanceManager.addBalance(
                player.uuid,
                product.price,
                refundContext(player, product, transactionId, "no_space")
            )
            return ShopTransactionResult.NoSpace
        }

        return ShopTransactionResult.Success
    }

    private fun processEntityPurchase(
        player: ServerPlayer,
        product: ShopProduct.EntityProduct,
        level: ServerLevel,
        transactionId: String,
    ): ShopTransactionResult {
        val balanceManager = PlayerBalanceManager.get(level)
        if (!balanceManager.removeBalance(player.uuid, product.price, purchaseContext(player, product, transactionId))) {
            return ShopTransactionResult.NotEnoughMoney
        }

        val platformResult = SpawnPlatformManager.getNextAvailablePlatform(product.spawnCategories, level.server)
        when (platformResult) {
            is SpawnPlatformResult.Available -> {
                val entityType = ForgeRegistries.ENTITY_TYPES.getValue(product.entityType)
                val entity = entityType?.create(platformResult.level)
                if (entity == null) {
                    balanceManager.addBalance(
                        player.uuid,
                        product.price,
                        refundContext(player, product, transactionId, "entity_create_failed")
                    )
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
                    balanceManager.addBalance(
                        player.uuid,
                        product.price,
                        refundContext(player, product, transactionId, "entity_spawn_failed")
                    )
                    return ShopTransactionResult.EntitySpawnFailed
                }

                return ShopTransactionResult.EntitySpawned(
                    platformName = platformResult.platform.name,
                    entityName = entity.displayName.string,
                )
            }

            is SpawnPlatformResult.AllOccupied -> {
                balanceManager.addBalance(
                    player.uuid,
                    product.price,
                    refundContext(player, product, transactionId, "spawn_platform_occupied")
                )
                return ShopTransactionResult.SpawnPlatformOccupied(platformResult.categories)
            }

            is SpawnPlatformResult.NoPlatforms -> {
                balanceManager.addBalance(
                    player.uuid,
                    product.price,
                    refundContext(player, product, transactionId, "no_spawn_platforms")
                )
                return ShopTransactionResult.NoSpawnPlatforms(platformResult.categories)
            }

            is SpawnPlatformResult.WorldNotLoaded -> {
                balanceManager.addBalance(
                    player.uuid,
                    product.price,
                    refundContext(player, product, transactionId, "world_not_loaded")
                )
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
            is SvoShopKitGateway.KitClaimResult.Error -> ShopTransactionResult.GenericFailure(
                "gui.svoshop.shop.transaction.kit_gateway_error",
                listOf(result.message),
            )
        }
    }

    private fun processS3KitPurchaseAsync(
        player: ServerPlayer,
        product: ShopProduct.S3KitProduct,
        level: ServerLevel,
        onResult: (ShopTransactionResult) -> Unit,
    ) {
        val balanceManager = PlayerBalanceManager.get(level)
        val transactionId = UUID.randomUUID().toString()
        if (!balanceManager.removeBalance(player.uuid, product.price, purchaseContext(player, product, transactionId))) {
            onResult(ShopTransactionResult.NotEnoughMoney)
            return
        }

        scope.launch {
            val kitDefinitionResult = S3KitStorageService.loadKitDefinitionSuspending(product.kitId)
            player.server.execute {
                if (kitDefinitionResult.isFailure) {
                    balanceManager.addBalance(
                        player.uuid,
                        product.price,
                        refundContext(player, product, transactionId, "kit_load_failed")
                    )
                    logger.error(
                        "Failed to load S3 kit '{}' for player '{}' ({})",
                        product.kitId,
                        player.scoreboardName,
                        player.uuid,
                        kitDefinitionResult.exceptionOrNull(),
                    )
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.kit_server_failed"))
                    return@execute
                }

                val deliveryResult = S3KitStorageService.deliverKitDefinition(player, kitDefinitionResult.getOrThrow())
                if (deliveryResult.isFailure) {
                    balanceManager.addBalance(
                        player.uuid,
                        product.price,
                        refundContext(player, product, transactionId, "kit_delivery_failed")
                    )
                    logger.error(
                        "Failed to deliver S3 kit '{}' to player '{}' ({})",
                        product.kitId,
                        player.scoreboardName,
                        player.uuid,
                        deliveryResult.exceptionOrNull(),
                    )
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.kit_server_failed"))
                    return@execute
                }

                notifyDroppedItems(player, product.kitId, deliveryResult.getOrThrow().droppedItems)
                onResult(ShopTransactionResult.Success)
            }
        }
    }

    private fun purchaseContext(
        player: ServerPlayer,
        product: ShopProduct,
        transactionId: String,
    ): BalanceChangeContext {
        return BalanceChangeContext(
            reason = "shop_purchase",
            actorId = player.uuid.toString(),
            transactionId = transactionId,
            metadata = productMetadata(product),
        )
    }

    private fun refundContext(
        player: ServerPlayer,
        product: ShopProduct,
        transactionId: String,
        failureReason: String,
    ): BalanceChangeContext {
        return BalanceChangeContext(
            reason = "shop_refund",
            actorId = player.uuid.toString(),
            transactionId = transactionId,
            metadata = productMetadata(product) + ("failureReason" to failureReason),
        )
    }

    private fun productMetadata(product: ShopProduct): Map<String, String> {
        return when (product) {
            is ShopProduct.ItemProduct -> mapOf(
                "productId" to product.id,
                "productType" to "item",
                "price" to product.price.toString(),
                "itemId" to ForgeRegistries.ITEMS.getKey(product.grantItemStack.item).toString(),
            )

            is ShopProduct.EntityProduct -> mapOf(
                "productId" to product.id,
                "productType" to "entity",
                "price" to product.price.toString(),
                "entityType" to product.entityType.toString(),
            )

            is ShopProduct.S3KitProduct -> mapOf(
                "productId" to product.id,
                "productType" to "s3_kit",
                "price" to product.price.toString(),
                "kitId" to product.kitId,
            )

            is ShopProduct.KitProduct -> mapOf(
                "productId" to product.id,
                "productType" to "kit",
                "kitId" to product.kitId,
            )

            is ShopProduct.BackendKitProduct -> mapOf(
                "productId" to product.id,
                "productType" to "backend_kit",
                "kitId" to product.kitId,
                "backendUserId" to product.backendUserId,
            )
        }
    }

    private fun notifyDroppedItems(player: ServerPlayer, kitId: String, droppedItems: Int) {
        if (droppedItems > 0) {
            player.sendSystemMessage(
                Component.translatable("message.svoshop.s3kit.overflow_dropped", kitId, droppedItems)
            )
        }
    }
}
