package ru.lavafrai.svogame.score.economy

import com.mojang.logging.LogUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import net.minecraft.network.chat.Component
import net.neoforged.neoforge.items.ItemHandlerHelper
import net.neoforged.neoforge.items.wrapper.PlayerMainInvWrapper
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.core.registries.BuiltInRegistries
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.loadout.LoadoutHistory
import ru.lavafrai.svogame.score.loadout.LoadoutLine
import ru.lavafrai.svogame.score.shop.BackendInventoryService
import ru.lavafrai.svogame.score.shop.NetworkDispatchers
import ru.lavafrai.svogame.score.shop.S3KitStorageService
import ru.lavafrai.svogame.score.shop.S3KitDefinition
import ru.lavafrai.svogame.gameMod.shared.api.SvoTeamResolver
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

        return LifePurchaseLimits.purchase(player, product) {
            when (product) {
                is ShopProduct.ItemProduct -> processItemPurchase(player, product, level, UUID.randomUUID().toString())
                is ShopProduct.EntityProduct -> processEntityPurchase(player, product, level, UUID.randomUUID().toString())
                is ShopProduct.KitProduct -> processKitClaim(player, product)
                is ShopProduct.PaidKitProduct -> product.definition?.let { buyKit(player, product, level, it) }
                    ?: ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.backend_async_required")
                is ShopProduct.BackendKitProduct -> ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.backend_async_required")
            }
        }.also { result ->
            if (result == ShopTransactionResult.Success && LoadoutHistory.supports(product)) {
                LoadoutHistory.record(player, listOf(LoadoutLine(product.id)))
            }
        }
    }

    fun processTransactionAsync(
        player: ServerPlayer,
        product: ShopProduct,
        level: ServerLevel,
        onResult: (ShopTransactionResult) -> Unit,
    ) {
        if (!canInteract(player, product)) {
            onResult(ShopTransactionResult.PermissionDenied)
            return
        }
        if (product is ShopProduct.PaidKitProduct && product.definition == null) {
            if (LifePurchaseLimits.claimed(player, product)) {
                onResult(ShopTransactionResult.GenericFailure(LifePurchaseLimits.CLAIMED))
                return
            }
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
        // Inventory.add can insert only part of the stack. Simulate first so a refund
        // never leaves the player with part of a purchase, including in creative mode.
        val inventory = PlayerMainInvWrapper(player.inventory)
        if (!ItemHandlerHelper.insertItemStacked(inventory, grantStack, true).isEmpty) {
            balanceManager.addBalance(
                player.uuid,
                product.price,
                refundContext(player, product, transactionId, "no_space")
            )
            return ShopTransactionResult.NoSpace
        }
        ItemHandlerHelper.insertItemStacked(inventory, grantStack, false)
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
                val entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(product.entityType).orElse(null)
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
                    entityName = (entity.displayName ?: entity.name).string,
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
        product: ShopProduct.PaidKitProduct,
        level: ServerLevel,
        onResult: (ShopTransactionResult) -> Unit,
    ) {
        val menu = player.containerMenu
        val team = SvoTeamResolver.resolve(player)
        val catalog = ShopConfigManager.catalogRevision
        scope.launch {
            val result = S3KitStorageService.loadKitDefinitionSuspending(product.kitId)
            level.server.execute {
                if (catalog != ShopConfigManager.catalogRevision || player.containerMenu !== menu ||
                    !menu.stillValid(player) || SvoTeamResolver.resolve(player) != team) {
                    onResult(ShopTransactionResult.PermissionDenied)
                    return@execute
                }
                val kit = result.getOrElse {
                    logger.error("Could not load S3 kit '{}'", product.kitId, it)
                    onResult(ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.kit_server_failed"))
                    return@execute
                }
                onResult(LifePurchaseLimits.purchase(player, product) { buyKit(player, product, level, kit) })
            }
        }
    }

    private fun buyKit(
        player: ServerPlayer,
        product: ShopProduct.PaidKitProduct,
        level: ServerLevel,
        kit: S3KitDefinition,
    ): ShopTransactionResult {
        if (!player.isAlive || player.isRemoved || player.serverLevel() !== level ||
            SvoTeamResolver.resolve(player).observer || !canInteract(player, product)) {
            return ShopTransactionResult.PermissionDenied
        }
        val balance = PlayerBalanceManager.get(level)
        val transaction = UUID.randomUUID().toString()
        if (product.price != 0 && !balance.removeBalance(player.uuid, product.price, purchaseContext(player, product, transaction))) {
            return ShopTransactionResult.NotEnoughMoney
        }
        val delivery = S3KitStorageService.deliverKitDefinition(player, kit).getOrElse {
            if (product.price != 0) {
                balance.addBalance(player.uuid, product.price, refundContext(player, product, transaction, "kit_delivery_failed"))
            }
            logger.error("Could not deliver purchased kit '{}'", product.kitId, it)
            return ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.kit_server_failed")
        }
        notifyDroppedItems(player, product.kitId, delivery.droppedItems)
        return ShopTransactionResult.Success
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
                "itemId" to BuiltInRegistries.ITEM.getKey(product.grantItemStack.item).toString(),
            )

            is ShopProduct.EntityProduct -> mapOf(
                "productId" to product.id,
                "productType" to "entity",
                "price" to product.price.toString(),
                "entityType" to product.entityType.toString(),
            )

            is ShopProduct.PaidKitProduct -> mapOf(
                "productId" to product.id,
                "productType" to if (product.definition == null) "s3_kit" else "match_kit",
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
