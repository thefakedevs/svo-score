package ru.lavafrai.svogame.score.shop

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.logging.LogUtils
import net.minecraft.server.level.ServerPlayer
import ru.lavafrai.svogame.score.config.BackendSettings
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import java.net.URLEncoder
import java.time.Instant
import kotlin.text.Charsets.UTF_8
import kotlinx.coroutines.withContext
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.core.registries.BuiltInRegistries
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem

object BackendLootboxService {
    private val logger = LogUtils.getLogger()

    @Volatile
    private var lootboxesByAssetKey: Map<String, BackendLootboxDefinition> = emptyMap()

    @Volatile
    private var lootboxesByAssetDefinitionId: Map<String, BackendLootboxDefinition> = emptyMap()

    @Volatile
    private var lastLootboxRefreshMillis: Long = 0

    data class BackendOwnedLootbox(
        val lootboxId: String,
        val assetDefinitionId: String,
        val assetKey: String,
        val displayName: String,
        val description: String?,
        val amount: Int,
        val isOpenable: Boolean,
        val imageUrl: String?,
    )

    data class BackendLootboxDetail(
        val lootbox: BackendOwnedLootbox,
        val drops: List<BackendLootboxDrop>,
    )

    data class BackendLootboxDrop(
        val rewardAssetDefinitionId: String,
        val rewardAssetKey: String,
        val rewardDisplayName: String,
        val amount: Int?,
        val durationSeconds: Long?,
        val weight: Long,
        val totalWeight: Long,
    )

    data class BackendOpenResult(
        val feed: List<BackendLootboxReward>,
        val winnerIndex: Int,
        val selectedReward: BackendLootboxReward,
        val reward: BackendLootboxReward,
        val wasCompensated: Boolean,
    )

    data class BackendLootboxReward(
        val assetKey: String,
        val displayName: String,
        val title: String,
        val ownershipModel: String,
        val amount: Int?,
        val durationSeconds: Long?,
        val rarity: String?,
    )

    private data class BackendLootboxDefinition(
        val id: String,
        val assetDefinitionId: String,
        val assetKey: String,
        val displayName: String,
        val description: String?,
        val isActive: Boolean,
    )

    private data class RawStackable(
        val assetKey: String,
        val assetDefinitionId: String,
        val amount: Int,
    )

    suspend fun getOwnedLootboxes(player: ServerPlayer): Result<List<BackendOwnedLootbox>> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return Result.success(emptyList())
        }
        return runCatching {
            refreshLootboxDefinitionsIfExpired(settings)
            BackendInventoryService.ensureAssetDefinitionsLoaded()
            val userId = BackendInventoryService.userId(player)
            logger.info(
                "Loading backend lootbox inventory for player '{}' ({}) as backend user '{}'",
                player.scoreboardName,
                player.uuid,
                userId,
            )
            val inventory = getJson(settings, "/api/admin/users/${path(userId)}/inventory")
            val stackables = inventory.objArray("stackables")
                .mapNotNull { stackable ->
                    val raw = RawStackable(
                        assetKey = stackable.string("assetKey") ?: return@mapNotNull null,
                        assetDefinitionId = stackable.string("assetDefinitionId") ?: return@mapNotNull null,
                        amount = stackable.int("amount").coerceAtLeast(0),
                    )
                    if (raw.amount <= 0) return@mapNotNull null
                    raw
                }
            logger.info(
                "Backend lootbox inventory for user '{}' returned {} positive stackables: {}",
                userId,
                stackables.size,
                stackables.joinToString(", ") { "${it.assetKey}/${it.assetDefinitionId} x${it.amount}" },
            )

            val lootboxes = stackables
                .mapNotNull { raw ->
                    val definition = lootboxesByAssetDefinitionId[raw.assetDefinitionId]
                        ?: lootboxesByAssetKey[raw.assetKey]
                    if (definition == null) {
                        logger.info(
                            "Skipping backend lootbox stackable '{}': no lootbox definition matched assetDefinitionId='{}' or assetKey='{}'",
                            raw.assetKey,
                            raw.assetDefinitionId,
                            raw.assetKey,
                        )
                        return@mapNotNull null
                    }

                    BackendOwnedLootbox(
                        lootboxId = definition.id,
                        assetDefinitionId = definition.assetDefinitionId.ifBlank { raw.assetDefinitionId },
                        assetKey = definition.assetKey.ifBlank { raw.assetKey },
                        displayName = definition.displayName.ifBlank { raw.assetKey },
                        description = definition.description,
                        amount = raw.amount,
                        isOpenable = definition.isActive,
                        imageUrl = BackendAssetImageService.getPublicImageUrl(raw.assetDefinitionId),
                    )
                }
                .sortedBy { it.displayName }
            logger.info("Backend lootbox inventory for user '{}' produced {} visible lootbox entries", userId, lootboxes.size)
            lootboxes
        }
    }

    suspend fun getLootboxDetail(ownedLootbox: BackendOwnedLootbox): Result<BackendLootboxDetail> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return Result.failure(IllegalStateException("Backend lootbox integration is disabled"))
        }
        return runCatching {
            val response = getJson(settings, "/api/admin/lootboxes/${path(ownedLootbox.lootboxId)}")
            val definition = parseLootboxDefinition(response.child("definition") ?: JsonObject()) ?: BackendLootboxDefinition(
                id = ownedLootbox.lootboxId,
                assetDefinitionId = ownedLootbox.assetDefinitionId,
                assetKey = ownedLootbox.assetKey,
                displayName = ownedLootbox.displayName,
                description = ownedLootbox.description,
                isActive = ownedLootbox.isOpenable,
            )
            val drops = response.objArray("drops")
                .filter { it.boolean("isActive") ?: true }
                .sortedWith(compareBy<JsonObject> { it.int("sortOrder") }.thenBy { it.string("rewardAssetDisplayName") ?: "" })
                .map { drop ->
                    BackendLootboxDrop(
                        rewardAssetDefinitionId = drop.string("rewardAssetDefinitionId")
                            ?: drop.string("reward_asset_definition_id")
                            ?: drop.string("assetDefinitionId")
                            ?: drop.string("asset_definition_id")
                            ?: "",
                        rewardAssetKey = drop.string("rewardAssetKey") ?: "",
                        rewardDisplayName = drop.string("rewardAssetDisplayName") ?: drop.string("rewardAssetKey") ?: "",
                        amount = drop.intOrNull("amount"),
                        durationSeconds = drop.longOrNull("durationSeconds"),
                        weight = drop.long("weight").coerceAtLeast(0L),
                        totalWeight = drop.long("totalWeight").coerceAtLeast(0L),
                    )
                }
            logger.info(
                "Loaded {} active drops for lootbox '{}': {}",
                drops.size,
                ownedLootbox.lootboxId,
                drops.joinToString(", ") { "${it.rewardDisplayName}/${it.rewardAssetKey}/${it.rewardAssetDefinitionId}" },
            )
            drops.filter { it.rewardAssetDefinitionId.isBlank() }.forEach { drop ->
                logger.warn(
                    "Lootbox '{}' drop '{}' has blank rewardAssetDefinitionId; icon image cannot be requested",
                    ownedLootbox.lootboxId,
                    drop.rewardDisplayName,
                )
            }

            BackendLootboxDetail(
                lootbox = ownedLootbox.copy(
                    assetDefinitionId = definition.assetDefinitionId.ifBlank { ownedLootbox.assetDefinitionId },
                    assetKey = definition.assetKey.ifBlank { ownedLootbox.assetKey },
                    displayName = definition.displayName.ifBlank { ownedLootbox.displayName },
                    description = definition.description ?: ownedLootbox.description,
                    isOpenable = definition.isActive,
                    imageUrl = BackendAssetImageService.getPublicImageUrl(definition.assetDefinitionId.ifBlank { ownedLootbox.assetDefinitionId }),
                ),
                drops = drops,
            )
        }
    }

    suspend fun openLootbox(player: ServerPlayer, assetKey: String, feedLength: Int = 48): Result<BackendOpenResult> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return Result.failure(IllegalStateException("Backend lootbox integration is disabled"))
        }
        return runCatching {
            refreshLootboxDefinitionsIfExpired(settings)
            val userId = BackendInventoryService.userId(player)
            val response = requestJson(
                settings = settings,
                method = "POST",
                path = "/api/admin/users/${path(userId)}/lootboxes/${path(assetKey)}/open",
                query = linkedMapOf(
                    "feedLength" to feedLength.toString(),
                    "locale" to "ru",
                ),
            )
            val result = parseOpenResult(response)
            logger.info(
                "Opened backend lootbox '{}' for user '{}': winnerIndex={}, selected='{}'/{}/amount={}, reward='{}'/{}/amount={}, compensated={}",
                assetKey,
                userId,
                result.winnerIndex,
                result.selectedReward.displayName,
                result.selectedReward.ownershipModel,
                result.selectedReward.amount,
                result.reward.displayName,
                result.reward.ownershipModel,
                result.reward.amount,
                result.wasCompensated,
            )
            result
        }
    }

    fun rewardIcon(assetKey: String, displayName: String, assetDefinitionId: String? = null): ItemStack {
        val definition = assetDefinitionByKey(assetKey)
        val fallbackId = BuiltInRegistries.ITEM.getKey(Items.PAPER)
        val assetId = assetDefinitionId?.takeIf { it.isNotBlank() }
            ?: definition?.assetDefinitionId?.takeIf { it.isNotBlank() }
            ?: BackendInventoryService.assetDefinitionIdByKey(assetKey).orEmpty()
        if (assetId.isBlank()) {
            logger.warn("Could not resolve asset definition id for reward '{}'/ '{}'; using paper icon", displayName, assetKey)
            return ItemStack(Items.PAPER).apply {
                set(DataComponents.CUSTOM_NAME, Component.literal(displayName))
            }
        }
        return NetworkAssetIconItem.createStack(
            assetId = assetId,
            imageUrl = BackendAssetImageService.getPublicImageUrl(assetId),
            fallbackItemId = fallbackId,
            fallbackName = Component.literal(displayName),
            cacheTtlSeconds = SvoShopCommonConfig.backendSnapshot().assetImageRefreshIntervalSeconds,
        ).apply {
            set(DataComponents.CUSTOM_NAME, Component.literal(displayName))
        }
    }

    fun rewardDisplayName(assetKey: String): String {
        return assetDefinitionByKey(assetKey)?.displayName?.takeIf { it.isNotBlank() }
            ?: BackendInventoryService.assetDisplayNameByKey(assetKey)?.takeIf { it.isNotBlank() }
            ?: assetKey
    }

    private suspend fun refreshLootboxDefinitionsIfExpired(settings: BackendSettings) {
        val refreshIntervalMillis = settings.assetRefreshIntervalSeconds.coerceAtLeast(10) * 1000L
        if (lootboxesByAssetKey.isEmpty() || Instant.now().toEpochMilli() - lastLootboxRefreshMillis >= refreshIntervalMillis) {
            refreshLootboxDefinitions(settings)
        }
    }

    private suspend fun refreshLootboxDefinitions(settings: BackendSettings) {
        val response = getJson(settings, "/api/admin/lootboxes")
        val definitions = response.asArrayObjects()
            .mapNotNull(::parseLootboxDefinition)

        lootboxesByAssetKey = definitions.associateBy { it.assetKey }
        lootboxesByAssetDefinitionId = definitions.associateBy { it.assetDefinitionId }
        lastLootboxRefreshMillis = Instant.now().toEpochMilli()
        logger.info("Loaded {} backend lootbox definitions for SvoShop", definitions.size)
        logger.info(
            "Backend lootbox definitions loaded for SvoShop: {}",
            definitions.joinToString(", ") { "${it.assetKey}/${it.assetDefinitionId}[lootbox=${it.id}, active=${it.isActive}]" },
        )
    }

    private fun parseLootboxDefinition(json: JsonObject): BackendLootboxDefinition? {
        val id = json.string("id") ?: return null
        return BackendLootboxDefinition(
            id = id,
            assetDefinitionId = json.string("assetDefinitionId") ?: "",
            assetKey = json.string("assetKey") ?: "",
            displayName = json.string("assetDisplayName") ?: json.string("displayName") ?: json.string("assetKey") ?: id,
            description = json.string("assetDescription") ?: json.string("description"),
            isActive = json.boolean("isActive") ?: true,
        )
    }

    private suspend fun getJson(settings: BackendSettings, path: String): JsonObject {
        return requestJson(settings, "GET", path)
    }

    private suspend fun requestJson(
        settings: BackendSettings,
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
    ): JsonObject {
        val url = settings.baseUrl + path + if (query.isEmpty()) "" else query.entries.joinToString("&", prefix = "?") { (key, value) ->
            "${queryValue(key)}=${queryValue(value)}"
        }
        logger.info("Backend lootbox request: {} {}", method, url)
        val response = withContext(NetworkDispatchers.dispatcher) {
            NetworkHttpClient.request(
                method = method,
                url = url,
                headers = mapOf(
                    "Authorization" to "Bearer ${settings.token}",
                    "Accept" to "application/json",
                ),
            )
        }
        if (!response.isSuccess()) {
            error("Backend lootbox request failed: ${response.statusCode}. Response: ${response.body}")
        }
        val element = JsonParser.parseString(response.body)
        return if (element.isJsonObject) {
            element.asJsonObject
        } else {
            JsonObject().also { it.add("items", element) }
        }
    }

    private fun path(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private fun queryValue(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private fun JsonObject.asArrayObjects(): List<JsonObject> {
        val array = get("items") as? JsonArray ?: return emptyList()
        return array.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
    }

    private fun JsonObject.objArray(name: String): List<JsonObject> {
        val array = get(name) as? JsonArray ?: return emptyList()
        return array.mapNotNull { if (it.isJsonObject) it.asJsonObject else null }
    }

    private fun JsonObject.child(name: String): JsonObject? {
        val value = get(name) ?: return null
        return if (value.isJsonObject) value.asJsonObject else null
    }

    private fun JsonObject.string(name: String): String? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isString) value.asString else null
    }

    private fun JsonObject.int(name: String): Int {
        val value = get(name) ?: return 0
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asInt else 0
    }

    private fun JsonObject.intOrNull(name: String): Int? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asInt else null
    }

    private fun JsonObject.long(name: String): Long {
        val value = get(name) ?: return 0L
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asLong else 0L
    }

    private fun JsonObject.longOrNull(name: String): Long? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asLong else null
    }

    private fun JsonObject.boolean(name: String): Boolean? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isBoolean) value.asBoolean else null
    }

    private fun assetDefinitionByKey(assetKey: String): BackendLootboxDefinition? {
        return lootboxesByAssetKey[assetKey]
            ?: lootboxesByAssetDefinitionId.values.firstOrNull { it.assetKey == assetKey }
    }

    private fun parseOpenResult(json: JsonObject): BackendOpenResult {
        return BackendOpenResult(
            feed = json.objArray("feed").map(::parseReward),
            winnerIndex = json.int("winnerIndex"),
            selectedReward = parseReward(json.child("selectedReward") ?: JsonObject()),
            reward = parseReward(json.child("reward") ?: JsonObject()),
            wasCompensated = json.boolean("wasCompensated") ?: false,
        )
    }

    private fun parseReward(json: JsonObject): BackendLootboxReward {
        val assetKey = json.string("assetKey") ?: ""
        val displayName = json.string("displayName") ?: json.string("title") ?: rewardDisplayName(assetKey)
        return BackendLootboxReward(
            assetKey = assetKey,
            displayName = displayName,
            title = json.string("title") ?: displayName,
            ownershipModel = json.string("ownershipModel")
                ?: json.string("ownership_model")
                ?: json.string("rewardOwnershipModel")
                ?: "",
            amount = json.intOrNull("amount")
                ?: json.intOrNull("stackableAmount")
                ?: json.intOrNull("grantedAmount"),
            durationSeconds = json.longOrNull("durationSeconds")
                ?: json.longOrNull("duration_seconds"),
            rarity = normalizeRarity(
                json.string("rarity")
                    ?: json.string("assetRarity")
                    ?: json.string("asset_rarity")
                    ?: BackendInventoryService.assetRarityByKey(assetKey),
            ),
        )
    }

    private fun normalizeRarity(value: String?): String? {
        return when (value?.lowercase()) {
            "common", "rare", "legendary" -> value.lowercase()
            else -> null
        }
    }
}
