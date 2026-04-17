package ru.lavafrai.svogame.score.gui

sealed class ShopTransactionResult {
    object Success : ShopTransactionResult()
    object NotEnoughMoney : ShopTransactionResult()
    object NoSpace : ShopTransactionResult()
    object PermissionDenied : ShopTransactionResult()
    object WorldNotLoaded : ShopTransactionResult()
    object EntitySpawnFailed : ShopTransactionResult()
    object KitUnavailable : ShopTransactionResult()
    data class KitStoredForLater(val leftoverItems: Int) : ShopTransactionResult()
    data class GenericFailure(val translationKey: String, val args: List<String> = emptyList()) : ShopTransactionResult()
    data class EntitySpawned(val platformName: String, val entityName: String) : ShopTransactionResult()
    data class SpawnPlatformOccupied(val categories: List<String>) : ShopTransactionResult()
    data class NoSpawnPlatforms(val categories: List<String>) : ShopTransactionResult()
}
