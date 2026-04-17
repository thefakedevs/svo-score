package ru.lavafrai.svogame.score.shop

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mojang.logging.LogUtils
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import net.minecraft.server.level.ServerPlayer
import ru.lavafrai.svogame.score.config.BackendSettings
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import java.net.URLEncoder
import java.time.Instant
import kotlin.text.Charsets.UTF_8

object BackendInventoryService {
    private val logger = LogUtils.getLogger()
    private val httpClient = HttpClient(CIO)

    @Volatile
    private var assetDefinitionsById: Map<String, BackendAssetDefinition> = emptyMap()

    @Volatile
    private var lastAssetRefreshMillis: Long = 0

    data class BackendKitStack(
        val assetKey: String,
        val assetDefinitionId: String,
        val amount: Int,
        val displayName: String,
        val description: String?,
    )

    private data class BackendAssetDefinition(
        val id: String,
        val key: String,
        val displayName: String,
        val description: String?,
        val assetKind: String?,
        val ownershipModel: String?,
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
            val inventory = getJson(settings, "/api/admin/users/${path(userId)}/inventory")
            val stackables = inventory.objArray("stackables")
                .mapNotNull { stackable ->
                    val assetKey = stackable.string("assetKey") ?: return@mapNotNull null
                    val assetDefinitionId = stackable.string("assetDefinitionId") ?: return@mapNotNull null
                    val amount = stackable.int("amount").coerceAtLeast(0)
                    if (amount <= 0) return@mapNotNull null
                    RawStackable(assetKey = assetKey, assetDefinitionId = assetDefinitionId, amount = amount)
                }

            if (stackables.any { it.assetDefinitionId !in assetDefinitionsById }) {
                refreshAssetDefinitions(settings)
            }

            stackables.mapNotNull { stackable ->
                val definition = assetDefinitionsById[stackable.assetDefinitionId] ?: return@mapNotNull null
                if (!definition.isStackableKit()) return@mapNotNull null
                BackendKitStack(
                    assetKey = stackable.assetKey,
                    assetDefinitionId = stackable.assetDefinitionId,
                    amount = stackable.amount,
                    displayName = definition.displayName.ifBlank { stackable.assetKey },
                    description = definition.description,
                )
            }.sortedBy { it.displayName }
        }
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
                method = HttpMethod.Post,
                path = "/api/admin/users/${path(userId)}/inventory/stackables/${path(assetKey)}$suffix",
                body = body,
            )
            val responseBody = response.bodyAsText()
            if (response.status.value !in 200..299) {
                error("Backend stackable mutation failed for '$assetKey': ${response.status}. Response: $responseBody")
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
                    "ownershipModel" to "stackable",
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
        lastAssetRefreshMillis = Instant.now().toEpochMilli()
        logger.info("Loaded {} backend asset definitions for SvoShop", result.size)
    }

    private suspend fun getJson(
        settings: BackendSettings,
        path: String,
        query: Map<String, String> = emptyMap(),
    ): JsonObject {
        val response = request(settings, HttpMethod.Get, path, query)
        val responseBody = response.bodyAsText()
        if (response.status.value !in 200..299) {
            error("Backend request failed: ${response.status}. Response: $responseBody")
        }
        return JsonParser.parseString(responseBody).asJsonObject
    }

    private suspend fun request(
        settings: BackendSettings,
        method: HttpMethod,
        path: String,
        query: Map<String, String> = emptyMap(),
        body: String = "",
    ) = httpClient.request(buildUrl(settings, path, query)) {
        this.method = method
        header(HttpHeaders.Authorization, "Bearer ${settings.token}")
        header(HttpHeaders.Accept, "application/json")
        if (body.isNotBlank()) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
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
