package ru.lavafrai.svogame.score.shop

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.logging.LogUtils
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import net.minecraft.server.level.ServerPlayer
import ru.lavafrai.svogame.score.config.BackendSettings
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import java.net.URLEncoder
import java.time.Instant
import kotlin.text.Charsets.UTF_8

object BackendLootboxService {
    private val logger = LogUtils.getLogger()
    private val httpClient = HttpClient(CIO)

    @Volatile
    private var lootboxesByAssetKey: Map<String, BackendLootboxDefinition> = emptyMap()

    @Volatile
    private var lootboxesByAssetDefinitionId: Map<String, BackendLootboxDefinition> = emptyMap()

    @Volatile
    private var lastLootboxRefreshMillis: Long = 0

    data class BackendOwnedLootbox(
        val lootboxId: String,
        val assetKey: String,
        val displayName: String,
        val description: String?,
        val amount: Int,
        val isOpenable: Boolean,
    )

    data class BackendLootboxDetail(
        val lootbox: BackendOwnedLootbox,
        val drops: List<BackendLootboxDrop>,
    )

    data class BackendLootboxDrop(
        val rewardAssetKey: String,
        val rewardDisplayName: String,
        val amount: Int?,
        val durationSeconds: Long?,
        val weight: Long,
        val totalWeight: Long,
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
            val userId = BackendInventoryService.userId(player)
            val inventory = getJson(settings, "/api/admin/users/${path(userId)}/inventory")
            inventory.objArray("stackables")
                .mapNotNull { stackable ->
                    val raw = RawStackable(
                        assetKey = stackable.string("assetKey") ?: return@mapNotNull null,
                        assetDefinitionId = stackable.string("assetDefinitionId") ?: return@mapNotNull null,
                        amount = stackable.int("amount").coerceAtLeast(0),
                    )
                    if (raw.amount <= 0) return@mapNotNull null

                    val definition = lootboxesByAssetDefinitionId[raw.assetDefinitionId]
                        ?: lootboxesByAssetKey[raw.assetKey]
                        ?: return@mapNotNull null

                    BackendOwnedLootbox(
                        lootboxId = definition.id,
                        assetKey = definition.assetKey.ifBlank { raw.assetKey },
                        displayName = definition.displayName.ifBlank { raw.assetKey },
                        description = definition.description,
                        amount = raw.amount,
                        isOpenable = definition.isActive,
                    )
                }
                .sortedBy { it.displayName }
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
                assetDefinitionId = "",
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
                        rewardAssetKey = drop.string("rewardAssetKey") ?: "",
                        rewardDisplayName = drop.string("rewardAssetDisplayName") ?: drop.string("rewardAssetKey") ?: "",
                        amount = drop.intOrNull("amount"),
                        durationSeconds = drop.longOrNull("durationSeconds"),
                        weight = drop.long("weight").coerceAtLeast(0L),
                        totalWeight = drop.long("totalWeight").coerceAtLeast(0L),
                    )
                }

            BackendLootboxDetail(
                lootbox = ownedLootbox.copy(
                    assetKey = definition.assetKey.ifBlank { ownedLootbox.assetKey },
                    displayName = definition.displayName.ifBlank { ownedLootbox.displayName },
                    description = definition.description ?: ownedLootbox.description,
                    isOpenable = definition.isActive,
                ),
                drops = drops,
            )
        }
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
        val response = httpClient.request(settings.baseUrl + path) {
            method = HttpMethod.Get
            header(HttpHeaders.Authorization, "Bearer ${settings.token}")
            header(HttpHeaders.Accept, "application/json")
        }
        val responseBody = response.bodyAsText()
        if (response.status.value !in 200..299) {
            error("Backend lootbox request failed: ${response.status}. Response: $responseBody")
        }
        val element = JsonParser.parseString(responseBody)
        return if (element.isJsonObject) {
            element.asJsonObject
        } else {
            JsonObject().also { it.add("items", element) }
        }
    }

    private fun path(value: String): String = URLEncoder.encode(value, UTF_8).replace("+", "%20")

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
}
