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

object BackendInventoryService {
    private val logger = LogUtils.getLogger()

    @Volatile
    private var assetDefinitionsById: Map<String, BackendAssetDefinition> = emptyMap()

    @Volatile
    private var assetDefinitionsByKey: Map<String, BackendAssetDefinition> = emptyMap()

    @Volatile
    private var lastAssetRefreshMillis: Long = 0

    data class BackendKitStack(
        val assetKey: String,
        val assetDefinitionId: String,
        val amount: Int,
        val displayName: String,
        val description: String?,
        val imageUrl: String?,
    )

    private data class BackendAssetDefinition(
        val id: String,
        val key: String,
        val displayName: String,
        val description: String?,
        val assetKind: String?,
        val ownershipModel: String?,
        val rarity: String?,
        val isActive: Boolean,
        val metadata: JsonObject?,
    ) {
        fun isStackableKit(): Boolean {
            return isActive &&
                ownershipModel.equals("stackable", ignoreCase = true) &&
                (assetKind.isKitValue() || metadata?.isKitTyped() == true)
        }
    }

    fun isEnabled(): Boolean = SvoShopCommonConfig.backendSnapshot().isEnabled()

    fun refreshIntervalTicks(): Int {
        return SvoShopCommonConfig.backendSnapshot().refreshIntervalSeconds.coerceAtLeast(1) * 20
    }

    fun userId(player: ServerPlayer): String {
        val settings = SvoShopCommonConfig.backendSnapshot()
        return when (settings.userIdSource) {
            "name", "username" -> player.scoreboardName
            else -> player.uuid.toString()
        }
    }

    suspend fun getKitStackables(player: ServerPlayer): Result<List<BackendKitStack>> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return Result.success(emptyList())
        }
        return runCatching {
            refreshAssetsIfExpired(settings)
            val userId = userId(player)
            logger.info(
                "Loading backend kit inventory for player '{}' ({}) as backend user '{}'",
                player.scoreboardName,
                player.uuid,
                userId,
            )
            val inventory = getJson(settings, "/api/admin/users/${path(userId)}/inventory")
            val stackables = inventory.objArray("stackables")
                .mapNotNull { stackable ->
                    val assetKey = stackable.string("assetKey") ?: return@mapNotNull null
                    val assetDefinitionId = stackable.string("assetDefinitionId") ?: return@mapNotNull null
                    val amount = stackable.int("amount").coerceAtLeast(0)
                    if (amount <= 0) return@mapNotNull null
                    RawStackable(assetKey = assetKey, assetDefinitionId = assetDefinitionId, amount = amount)
                }
            logger.info(
                "Backend kit inventory for user '{}' returned {} positive stackables: {}",
                userId,
                stackables.size,
                stackables.joinToString(", ") { "${it.assetKey}/${it.assetDefinitionId} x${it.amount}" },
            )

            if (stackables.any { it.assetDefinitionId !in assetDefinitionsById }) {
                logger.info(
                    "Refreshing backend asset definitions because kit inventory has unknown definition ids: {}",
                    stackables.filter { it.assetDefinitionId !in assetDefinitionsById }
                        .joinToString(", ") { it.assetDefinitionId },
                )
                refreshAssetDefinitions(settings)
            }

            val kits = stackables.mapNotNull { stackable ->
                val definition = assetDefinitionsById[stackable.assetDefinitionId]
                if (definition == null) {
                    logger.info(
                        "Skipping backend kit stackable '{}': asset definition '{}' was not found",
                        stackable.assetKey,
                        stackable.assetDefinitionId,
                    )
                    return@mapNotNull null
                }
                if (!definition.isStackableKit()) {
                    logger.info(
                        "Skipping backend kit stackable '{}': definition id='{}', key='{}', kind='{}', ownership='{}', active={} is not a stackable kit",
                        stackable.assetKey,
                        definition.id,
                        definition.key,
                        definition.assetKind,
                        definition.ownershipModel,
                        definition.isActive,
                    )
                    return@mapNotNull null
                }
                BackendKitStack(
                    assetKey = stackable.assetKey,
                    assetDefinitionId = stackable.assetDefinitionId,
                    amount = stackable.amount,
                    displayName = definition.displayName.ifBlank { stackable.assetKey },
                    description = definition.description,
                    imageUrl = BackendAssetImageService.getPublicImageUrl(stackable.assetDefinitionId),
                )
            }.sortedBy { it.displayName }
            logger.info("Backend kit inventory for user '{}' produced {} visible kit entries", userId, kits.size)
            kits
        }
    }

    suspend fun ensureAssetDefinitionsLoaded() {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (settings.isEnabled()) {
            refreshAssetsIfExpired(settings)
        }
    }

    fun assetDefinitionIdByKey(assetKey: String): String? {
        return assetDefinitionsByKey[assetKey]?.id
    }

    fun assetDisplayNameByKey(assetKey: String): String? {
        return assetDefinitionsByKey[assetKey]?.displayName
    }

    fun assetRarityByKey(assetKey: String): String? {
        return assetDefinitionsByKey[assetKey]?.rarity
    }

    suspend fun consumeKit(player: ServerPlayer, assetKey: String): Result<Unit> {
        return mutateStackable(player, assetKey, "/remove", "svoshop_kit_claim", "SvoShop S3 kit claim")
    }

    suspend fun refundKit(player: ServerPlayer, assetKey: String): Result<Unit> {
        return mutateStackable(player, assetKey, "/add", "svoshop_kit_claim_rollback", "SvoShop kit claim rollback")
    }

    private suspend fun mutateStackable(
        player: ServerPlayer,
        assetKey: String,
        suffix: String,
        reasonCode: String,
        reasonText: String,
    ): Result<Unit> {
        val settings = SvoShopCommonConfig.backendSnapshot()
        if (!settings.isEnabled()) {
            return Result.failure(IllegalStateException("Backend inventory integration is disabled"))
        }
        return runCatching {
            val userId = userId(player)
            val body = """
                {"amount":1,"reasonCode":"$reasonCode","reasonText":"$reasonText"}
            """.trimIndent()
            val response = request(
                settings = settings,
                method = "POST",
                path = "/api/admin/users/${path(userId)}/inventory/stackables/${path(assetKey)}$suffix",
                body = body,
            )
            if (!response.isSuccess()) {
                error("Backend stackable mutation failed for '$assetKey': ${response.statusCode}. Response: ${response.body}")
            }
        }
    }

    private suspend fun refreshAssetsIfExpired(settings: BackendSettings) {
        val refreshIntervalMillis = settings.assetRefreshIntervalSeconds.coerceAtLeast(10) * 1000L
        if (assetDefinitionsById.isEmpty() || Instant.now().toEpochMilli() - lastAssetRefreshMillis >= refreshIntervalMillis) {
            refreshAssetDefinitions(settings)
        }
    }

    private suspend fun refreshAssetDefinitions(settings: BackendSettings) {
        val result = linkedMapOf<String, BackendAssetDefinition>()
        var page = 1
        var totalPages = 1

        while (page <= totalPages) {
            val response = getJson(
                settings = settings,
                path = "/api/admin/assets",
                query = linkedMapOf(
                    "page" to page.toString(),
                    "perPage" to "200",
                ),
            )
            response.objArray("items")
                .mapNotNull(::parseAssetDefinition)
                .forEach { definition -> result[definition.id] = definition }
            totalPages = response.int("totalPages").coerceAtLeast(1)
            page++
        }

        assetDefinitionsById = result
        assetDefinitionsByKey = result.values.associateBy { it.key }
        lastAssetRefreshMillis = Instant.now().toEpochMilli()
        logger.info("Loaded {} backend asset definitions for SvoShop", result.size)
        logger.info(
            "Backend asset definitions loaded for SvoShop: {}",
            result.values.joinToString(", ") { "${it.key}/${it.id}[kind=${it.assetKind}, ownership=${it.ownershipModel}, active=${it.isActive}]" },
        )
    }

    private suspend fun getJson(
        settings: BackendSettings,
        path: String,
        query: Map<String, String> = emptyMap(),
    ): JsonObject {
        val response = request(settings, "GET", path, query)
        if (!response.isSuccess()) {
            error("Backend request failed: ${response.statusCode}. Response: ${response.body}")
        }
        return JsonParser.parseString(response.body).asJsonObject
    }

    private suspend fun request(
        settings: BackendSettings,
        method: String,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: String = "",
    ) = withContext(NetworkDispatchers.dispatcher) {
        val url = buildUrl(settings, path, query)
        logger.info("Backend request: {} {}", method, url)
        NetworkHttpClient.request(
            method = method,
            url = url,
            headers = mapOf(
                "Authorization" to "Bearer ${settings.token}",
                "Accept" to "application/json",
            ),
            body = body,
            contentType = "application/json",
        )
    }

    private fun buildUrl(settings: BackendSettings, path: String, query: Map<String, String>): String {
        val normalizedPath = if (path.startsWith("/")) path else "/$path"
        val queryString = query.entries.joinToString("&") { (key, value) -> "${query(key)}=${query(value)}" }
        return settings.baseUrl + normalizedPath + if (queryString.isBlank()) "" else "?$queryString"
    }

    private fun path(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private fun query(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

    private fun JsonObject.objArray(name: String): List<JsonObject> {
        val array = get(name) as? JsonArray ?: return emptyList()
        return array.mapNotNull { it.asJsonObjectOrNull() }
    }

    private fun JsonObject.string(name: String): String? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isString) value.asString else null
    }

    private fun JsonObject.int(name: String): Int {
        val value = get(name) ?: return 0
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isNumber) value.asInt else 0
    }

    private fun JsonObject.isKitTyped(): Boolean {
        return string("type").isKitValue() ||
            string("kind").isKitValue() ||
            string("assetKind").isKitValue() ||
            string("asset_kind").isKitValue() ||
            child("asset")?.isKitTyped() == true ||
            child("assetDefinition")?.isKitTyped() == true ||
            child("metadata")?.isKitTyped() == true
    }

    private fun JsonObject.child(name: String): JsonObject? = get(name)?.asJsonObjectOrNull()

    private fun String?.isKitValue(): Boolean = equals("item", ignoreCase = true)

    private fun com.google.gson.JsonElement.asJsonObjectOrNull(): JsonObject? {
        return if (isJsonObject) asJsonObject else null
    }

    private fun parseAssetDefinition(json: JsonObject): BackendAssetDefinition? {
        val id = json.string("id") ?: return null
        return BackendAssetDefinition(
            id = id,
            key = json.string("key") ?: "",
            displayName = json.string("displayName") ?: json.string("display_name") ?: json.string("key") ?: id,
            description = json.string("description"),
            assetKind = json.string("assetKind") ?: json.string("asset_kind") ?: json.string("type"),
            ownershipModel = json.string("ownershipModel") ?: json.string("ownership_model"),
            rarity = json.string("rarity"),
            isActive = json.boolean("isActive") ?: json.boolean("is_active") ?: false,
            metadata = json.child("metadata"),
        )
    }

    private fun JsonObject.boolean(name: String): Boolean? {
        val value = get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isBoolean) value.asBoolean else null
    }

    private data class RawStackable(
        val assetKey: String,
        val assetDefinitionId: String,
        val amount: Int,
    )
}
