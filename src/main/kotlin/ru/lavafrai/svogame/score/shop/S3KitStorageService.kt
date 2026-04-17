package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import com.mojang.datafixers.util.Pair
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import net.minecraft.commands.SharedSuggestionProvider
import net.minecraft.nbt.TagParser
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraftforge.registries.ForgeRegistries
import ru.lavafrai.svogame.score.config.S3Settings
import ru.lavafrai.svogame.score.config.SvoShopCommonConfig
import java.io.ByteArrayInputStream
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.text.Charsets.UTF_8
import kotlinx.coroutines.runBlocking

object S3KitStorageService {
    private val logger = LogUtils.getLogger()
    private val httpClient = HttpClient(CIO)

    @Volatile
    private var state: State = State.Disabled

    private sealed class State {
        object Disabled : State()
        data class Enabled(
            val settings: S3Settings,
            val normalizedPrefix: String,
            val knownKitIds: Set<String>,
        ) : State()
    }

    data class DeliverySummary(
        val deliveredItems: Int,
        val droppedItems: Int,
    )

    data class ExportSummary(
        val itemCount: Int,
    )

    fun initialize() {
        val settings = SvoShopCommonConfig.snapshot()
        if (!settings.isEnabled()) {
            state = State.Disabled
            logger.info("SvoShop S3 kit storage is disabled")
            return
        }

        val normalizedPrefix = normalizePrefix(settings.kitsPrefix)
        try {
            runBlocking {
                ensureBucket(settings)
                ensurePrefixMarker(settings, normalizedPrefix)
                val ids = safeListKitIds(settings, normalizedPrefix).toSortedSet()
                state = State.Enabled(settings, normalizedPrefix, ids)
                logger.info(
                    "Initialized SvoShop S3 kit storage: endpoint={}, bucket={}, prefix={}, kits={}",
                    settings.endpoint,
                    settings.bucket,
                    normalizedPrefix.ifBlank { "<root>" },
                    ids.size,
                )
            }
        } catch (error: Exception) {
            state = State.Disabled
            logger.error("Failed to initialize SvoShop S3 kit storage", error)
        }
    }

    fun isEnabled(): Boolean = state is State.Enabled

    fun listKitIds(): List<String> {
        val enabled = state as? State.Enabled ?: return emptyList()
        return enabled.knownKitIds.toList().sorted()
    }

    fun loadKitDefinition(id: String): Result<S3KitDefinition> {
        return runBlocking {
            loadKitDefinitionSuspending(id)
        }
    }

    suspend fun loadKitDefinitionSuspending(id: String): Result<S3KitDefinition> {
        val enabled = state as? State.Enabled ?: return Result.failure(IllegalStateException("S3 kit storage is disabled"))
        return runCatching {
            val objectKey = buildKitObjectKey(enabled.normalizedPrefix, id)
            val response = performSignedRequestResponse(
                settings = enabled.settings,
                method = "GET",
                rawPath = "/" + encodePathSegment(enabled.settings.bucket) + "/" + encodeObjectKey(objectKey),
                queryParameters = emptyMap(),
            )
            val responseBody = response.bodyAsText()
            if (response.status == HttpStatusCode.NotFound) {
                error("Kit '$id' was not found in S3")
            }
            if (!response.status.isSuccessStatus()) {
                error("Failed to load S3 kit '$id': ${response.status}. Response: $responseBody")
            }
            parseKitYaml(id, responseBody)
        }
    }

    fun loadKitIntoPlayer(player: ServerPlayer, id: String): Result<DeliverySummary> {
        return loadKitDefinition(id).mapCatching { definition ->
            deliverKit(player, definition)
        }
    }

    fun deliverKitDefinition(player: ServerPlayer, definition: S3KitDefinition): Result<DeliverySummary> {
        return runCatching {
            deliverKit(player, definition)
        }
    }

    fun exportPlayerKit(player: ServerPlayer, id: String): Result<ExportSummary> {
        val enabled = state as? State.Enabled ?: return Result.failure(IllegalStateException("S3 kit storage is disabled"))
        return runCatching {
            val definition = capturePlayerKit(player, id)
            val yamlContent = renderKitYaml(definition)
            runBlocking {
                val objectKey = buildKitObjectKey(enabled.normalizedPrefix, id)
                val response = performSignedRequestResponse(
                    settings = enabled.settings,
                    method = "PUT",
                    rawPath = "/" + encodePathSegment(enabled.settings.bucket) + "/" + encodeObjectKey(objectKey),
                    queryParameters = emptyMap(),
                    body = yamlContent,
                    contentType = "application/x-yaml; charset=utf-8",
                )
                val responseBody = response.bodyAsText()
                if (!response.status.isSuccessStatus()) {
                    error("Failed to upload S3 kit '$id': ${response.status}. Response: $responseBody")
                }
                val refreshedIds = listKitIdsInternal(enabled.settings, enabled.normalizedPrefix).toSortedSet()
                state = enabled.copy(knownKitIds = refreshedIds)
            }
            ExportSummary(definition.items.size)
        }
    }

    private fun parseKitYaml(requestedId: String, yamlText: String): S3KitDefinition {
        val lines = yamlText.replace("\r\n", "\n").replace('\r', '\n').lines()
        var currentId: String? = null
        var currentDisplayName: String? = null
        val items = mutableListOf<S3KitItem>()
        var index = 0

        fun nextMeaningfulLine(startExclusive: Int): Int {
            var i = startExclusive + 1
            while (i < lines.size) {
                val line = lines[i]
                if (line.isBlank() || line.trimStart().startsWith("#")) {
                    i++
                    continue
                }
                return i
            }
            return lines.size
        }

        while (index < lines.size) {
            val rawLine = lines[index]
            val line = rawLine.trim()
            if (line.isBlank() || line.startsWith("#")) {
                index++
                continue
            }

            when {
                line.startsWith("id:") -> {
                    currentId = parseScalarValue(line.removePrefix("id:").trim())
                    index++
                }
                line.startsWith("displayName:") -> {
                    currentDisplayName = parseScalarValue(line.removePrefix("displayName:").trim())
                    index++
                }
                line == "items:" || line == "items: []" -> {
                    if (line == "items: []") {
                        index++
                        continue
                    }
                    index++
                    while (index < lines.size) {
                        val itemLine = lines[index]
                        val trimmedItemLine = itemLine.trim()
                        if (trimmedItemLine.isBlank() || trimmedItemLine.startsWith("#")) {
                            index++
                            continue
                        }
                        if (!trimmedItemLine.startsWith("- ")) {
                            break
                        }

                        val fields = linkedMapOf<String, String>()
                        var nbt: String? = null
                        val firstField = trimmedItemLine.removePrefix("- ").trim()
                        if (firstField.isNotBlank()) {
                            val separator = firstField.indexOf(':')
                            require(separator > 0) { "Invalid S3 kit item header: $trimmedItemLine" }
                            fields[firstField.substring(0, separator).trim()] = parseScalarValue(firstField.substring(separator + 1).trim())
                        }

                        index++
                        while (index < lines.size) {
                            val fieldLine = lines[index]
                            if (fieldLine.trim().isBlank() || fieldLine.trimStart().startsWith("#")) {
                                index++
                                continue
                            }
                            val indent = fieldLine.indexOfFirst { !it.isWhitespace() }.takeIf { it >= 0 } ?: 0
                            if (indent < 4) {
                                break
                            }
                            val trimmedFieldLine = fieldLine.trim()
                            if (trimmedFieldLine.startsWith("nbt: |-")) {
                                val blockLines = mutableListOf<String>()
                                index++
                                while (index < lines.size) {
                                    val blockLine = lines[index]
                                    val blockIndent = blockLine.indexOfFirst { !it.isWhitespace() }.takeIf { it >= 0 } ?: 0
                                    if (blockLine.trim().isNotBlank() && blockIndent < 6) {
                                        break
                                    }
                                    blockLines += blockLine.removePrefix("      ")
                                    index++
                                }
                                nbt = blockLines.joinToString("\n").trimEnd()
                                continue
                            }

                            val separator = trimmedFieldLine.indexOf(':')
                            require(separator > 0) { "Invalid S3 kit item field: $trimmedFieldLine" }
                            fields[trimmedFieldLine.substring(0, separator).trim()] =
                                parseScalarValue(trimmedFieldLine.substring(separator + 1).trim())
                            index++
                        }

                        items += S3KitItem(
                            slot = S3KitSlot.parse(fields["slot"] ?: error("S3 kit item is missing slot")),
                            itemId = fields["item"] ?: error("S3 kit item is missing item"),
                            count = (fields["count"]?.toIntOrNull() ?: 1).coerceAtLeast(1),
                            nbt = nbt?.takeIf { it.isNotBlank() },
                        )
                    }
                }
                else -> {
                    val nextIndex = nextMeaningfulLine(index)
                    index = if (nextIndex == index) index + 1 else nextIndex
                }
            }
        }

        val resolvedId = currentId?.takeIf { it.isNotBlank() } ?: requestedId
        return S3KitDefinition(
            id = resolvedId,
            displayName = currentDisplayName?.takeIf { it.isNotBlank() } ?: resolvedId,
            items = items,
        )
    }

    private fun capturePlayerKit(player: ServerPlayer, id: String): S3KitDefinition {
        val items = buildList {
            for (hotbarSlot in 0..8) {
                addIfPresent(player.inventory.items[hotbarSlot], S3KitSlot.Hotbar(hotbarSlot))
            }
            for (inventorySlot in 0..26) {
                addIfPresent(player.inventory.items[inventorySlot + 9], S3KitSlot.Inventory(inventorySlot))
            }
            addIfPresent(player.inventory.armor[3], S3KitSlot.Armor(S3ArmorSlot.HEAD))
            addIfPresent(player.inventory.armor[2], S3KitSlot.Armor(S3ArmorSlot.CHEST))
            addIfPresent(player.inventory.armor[1], S3KitSlot.Armor(S3ArmorSlot.LEGS))
            addIfPresent(player.inventory.armor[0], S3KitSlot.Armor(S3ArmorSlot.FEET))
        }
        return S3KitDefinition(
            id = id,
            displayName = id,
            items = items,
        )
    }

    private fun MutableList<S3KitItem>.addIfPresent(stack: ItemStack, slot: S3KitSlot) {
        if (stack.isEmpty) {
            return
        }
        val itemId = ForgeRegistries.ITEMS.getKey(stack.item)?.toString() ?: return
        add(
            S3KitItem(
                slot = slot,
                itemId = itemId,
                count = stack.count.coerceAtLeast(1),
                nbt = stack.tag?.toString(),
            )
        )
    }

    private fun deliverKit(player: ServerPlayer, definition: S3KitDefinition): DeliverySummary {
        var deliveredItems = 0
        var droppedItems = 0

        definition.items.forEach { entry ->
            val stack = buildItemStack(entry)
            deliveredItems += stack.count
            if (tryPlacePreferred(player, entry.slot, stack.copy())) {
                return@forEach
            }
            if (tryPlaceInRange(player, 0..8, stack.copy())) {
                return@forEach
            }
            if (tryPlaceInRange(player, 9..35, stack.copy())) {
                return@forEach
            }
            player.drop(stack.copy(), false)
            droppedItems += stack.count
        }

        player.inventory.setChanged()
        player.inventoryMenu.broadcastChanges()
        player.containerMenu.broadcastChanges()
        return DeliverySummary(deliveredItems = deliveredItems, droppedItems = droppedItems)
    }

    private fun buildItemStack(entry: S3KitItem): ItemStack {
        val item = ForgeRegistries.ITEMS.getValue(ResourceLocation(entry.itemId))
            ?: error("Unknown item in S3 kit '${entry.itemId}'")
        return ItemStack(item, entry.count).apply {
            if (!entry.nbt.isNullOrBlank()) {
                tag = TagParser.parseTag(entry.nbt)
            }
        }
    }

    private fun tryPlacePreferred(player: ServerPlayer, slot: S3KitSlot, stack: ItemStack): Boolean {
        return when (slot) {
            is S3KitSlot.Hotbar -> tryPlaceMainInventorySlot(player, slot.index, stack)
            is S3KitSlot.Inventory -> tryPlaceMainInventorySlot(player, slot.index + 9, stack)
            is S3KitSlot.Armor -> tryPlaceArmorSlot(player, slot.slot, stack)
        }
    }

    private fun tryPlaceInRange(player: ServerPlayer, range: IntRange, stack: ItemStack): Boolean {
        range.forEach { index ->
            if (tryPlaceMainInventorySlot(player, index, stack)) {
                return true
            }
        }
        return false
    }

    private fun tryPlaceMainInventorySlot(player: ServerPlayer, index: Int, stack: ItemStack): Boolean {
        val current = player.inventory.items[index]
        if (!current.isEmpty) {
            return false
        }
        player.inventory.items[index] = stack
        return true
    }

    private fun tryPlaceArmorSlot(player: ServerPlayer, armorSlot: S3ArmorSlot, stack: ItemStack): Boolean {
        val equipmentSlot = when (armorSlot) {
            S3ArmorSlot.HEAD -> EquipmentSlot.HEAD
            S3ArmorSlot.CHEST -> EquipmentSlot.CHEST
            S3ArmorSlot.LEGS -> EquipmentSlot.LEGS
            S3ArmorSlot.FEET -> EquipmentSlot.FEET
        }
        val current = player.getItemBySlot(equipmentSlot)
        if (!current.isEmpty) {
            return false
        }
        player.setItemSlot(equipmentSlot, stack)
        player.connection.send(ClientboundSetEquipmentPacket(player.id, listOf(Pair.of(equipmentSlot, stack.copy()))))
        return true
    }

    private suspend fun ensureBucket(settings: S3Settings) {
        val probeResponse = performSignedRequestResponse(
            settings = settings,
            method = "GET",
            rawPath = "/" + encodePathSegment(settings.bucket),
            queryParameters = linkedMapOf(
                "list-type" to "2",
                "max-keys" to "1",
            ),
        )
        if (probeResponse.status.isSuccessStatus()) {
            return
        }
        if (probeResponse.status != HttpStatusCode.NotFound) {
            val responseBody = probeResponse.bodyAsText()
            error("Could not check S3 bucket '${settings.bucket}': ${probeResponse.status}. Response: $responseBody")
        }

        val createResponse = performSignedRequestResponse(
            settings = settings,
            method = "PUT",
            rawPath = "/" + encodePathSegment(settings.bucket),
            queryParameters = emptyMap(),
        )
        if (createResponse.status.isSuccessStatus() || createResponse.status == HttpStatusCode.Conflict) {
            return
        }
        val responseBody = createResponse.bodyAsText()
        error("Could not create S3 bucket '${settings.bucket}': ${createResponse.status}. Response: $responseBody")
    }

    private suspend fun ensurePrefixMarker(settings: S3Settings, normalizedPrefix: String) {
        if (normalizedPrefix.isBlank()) {
            return
        }
        val response = performSignedRequestResponse(
            settings = settings,
            method = "PUT",
            rawPath = "/" + encodePathSegment(settings.bucket) + "/" + encodeObjectKey("$normalizedPrefix/"),
            queryParameters = emptyMap(),
            body = "",
        )
        if (!response.status.isSuccessStatus()) {
            val responseBody = response.bodyAsText()
            error("Could not create S3 prefix marker '$normalizedPrefix/': ${response.status}. Response: $responseBody")
        }
    }

    private suspend fun safeListKitIds(settings: S3Settings, normalizedPrefix: String): List<String> {
        return try {
            listKitIdsInternal(settings, normalizedPrefix)
        } catch (error: Exception) {
            logger.warn(
                "Failed to prefetch S3 kit ids for bucket '{}' and prefix '{}'; continuing with empty suggestion list",
                settings.bucket,
                normalizedPrefix,
                error,
            )
            emptyList()
        }
    }

    private suspend fun listKitIdsInternal(settings: S3Settings, normalizedPrefix: String): List<String> {
        val prefix = if (normalizedPrefix.isBlank()) "" else "$normalizedPrefix/"
        val response = performSignedRequestResponse(
            settings = settings,
            method = "GET",
            rawPath = "/" + encodePathSegment(settings.bucket),
            queryParameters = linkedMapOf(
                "list-type" to "2",
                "prefix" to prefix,
            ),
        )
        if (!response.status.isSuccessStatus()) {
            error("Could not list S3 kits: ${response.status}")
        }

        val xml = response.bodyAsText()
        val keys = parseListBucketKeys(xml)
        return keys
            .filter { it.endsWith(".yml", ignoreCase = true) }
            .mapNotNull { key ->
                val normalizedKey = key.trimStart('/')
                val relative = if (prefix.isBlank()) normalizedKey else normalizedKey.removePrefix(prefix)
                relative.takeIf { normalizedKey == key.trimStart('/') && (prefix.isBlank() || normalizedKey.startsWith(prefix)) }
                    ?.takeIf { !it.contains('/') }
                    ?.removeSuffix(".yml")
            }
            .sorted()
    }

    private suspend fun performSignedRequestResponse(
        settings: S3Settings,
        method: String,
        rawPath: String,
        queryParameters: Map<String, String>,
        body: String = "",
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): HttpResponse {
        val timestamp = ZonedDateTime.now(ZoneOffset.UTC)
        val amzDate = timestamp.format(DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'"))
        val dateStamp = timestamp.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
        val endpointUri = URI.create(settings.endpoint)
        val hostHeader = buildHostHeader(endpointUri)
        val canonicalUri = normalizeCanonicalUri(endpointUri.rawPath.orEmpty(), rawPath)
        val canonicalQuery = buildCanonicalQuery(queryParameters)
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val payloadHash = sha256Hex(bodyBytes)
        val credentialScope = "$dateStamp/${settings.region}/s3/aws4_request"
        val canonicalHeaderMap = linkedMapOf(
            "host" to hostHeader,
            "x-amz-content-sha256" to payloadHash,
            "x-amz-date" to amzDate,
        )
        if (contentType != null && body.isNotEmpty()) {
            canonicalHeaderMap["content-type"] = contentType.trim()
        }
        extraHeaders.forEach { (name, value) ->
            canonicalHeaderMap[name.lowercase()] = value.trim()
        }
        val sortedHeaders = canonicalHeaderMap.toSortedMap()
        val canonicalHeaders = buildString {
            sortedHeaders.forEach { (name, value) ->
                append(name).append(':').append(value).append('\n')
            }
        }
        val signedHeaderNames = sortedHeaders.keys.joinToString(";")
        val canonicalRequest = listOf(
            method,
            canonicalUri,
            canonicalQuery,
            canonicalHeaders,
            signedHeaderNames,
            payloadHash,
        ).joinToString("\n")
        val stringToSign = listOf(
            "AWS4-HMAC-SHA256",
            amzDate,
            credentialScope,
            sha256Hex(canonicalRequest.toByteArray(StandardCharsets.UTF_8)),
        ).joinToString("\n")
        val signature = hmacSha256Hex(signingKey(settings.secretKey, dateStamp, settings.region), stringToSign)
        val authorization = "AWS4-HMAC-SHA256 Credential=${settings.accessKey}/$credentialScope, SignedHeaders=$signedHeaderNames, Signature=$signature"
        val queryString = buildUrlQueryString(queryParameters)
        val baseUrl = "${endpointUri.scheme}://$hostHeader$canonicalUri"
        val fullUrl = if (queryString.isBlank()) baseUrl else "$baseUrl?$queryString"

        return httpClient.request(fullUrl) {
            this.method = HttpMethod.parse(method)
            sortedHeaders.forEach { (name, value) -> header(name, value) }
            header(HttpHeaders.Authorization, authorization)
            if (body.isNotEmpty()) {
                setBody(body)
            }
        }
    }

    private fun buildHostHeader(uri: URI): String {
        return if (uri.port == -1) uri.host else "${uri.host}:${uri.port}"
    }

    private fun buildKitObjectKey(prefix: String, id: String): String {
        return if (prefix.isBlank()) "$id.yml" else "$prefix/$id.yml"
    }

    private fun normalizePrefix(prefix: String): String {
        return prefix.trim().trim('/').replace("\\", "/")
    }

    private fun renderKitYaml(definition: S3KitDefinition): String {
        val escapedDisplayName = definition.displayName.replace("'", "''")
        val builder = StringBuilder()
        builder.append("id: ").append(definition.id).append('\n')
        builder.append("displayName: '").append(escapedDisplayName).append("'\n")
        if (definition.items.isEmpty()) {
            builder.append("items: []\n")
            return builder.toString()
        }
        builder.append("items:\n")
        definition.items.forEach { item ->
            builder.append("  - slot: ").append(item.slot.serialized()).append('\n')
            builder.append("    item: ").append(item.itemId).append('\n')
            builder.append("    count: ").append(item.count).append('\n')
            item.nbt?.let { nbt ->
                builder.append("    nbt: |-\n")
                nbt.lines().forEach { line ->
                    builder.append("      ").append(line).append('\n')
                }
            }
        }
        return builder.toString()
    }

    private fun buildCanonicalQuery(queryParameters: Map<String, String>): String {
        return queryParameters.entries
            .sortedBy { awsEncode(it.key) }
            .joinToString("&") { "${awsEncode(it.key)}=${awsEncode(it.value)}" }
    }

    private fun buildUrlQueryString(queryParameters: Map<String, String>): String {
        return queryParameters.entries.joinToString("&") { "${awsEncode(it.key)}=${awsEncode(it.value)}" }
    }

    private fun normalizeCanonicalUri(basePath: String, rawPath: String): String {
        val normalizedBase = if (basePath.isBlank() || basePath == "/") "" else basePath.trimEnd('/')
        val normalizedRaw = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        return (normalizedBase + normalizedRaw).ifBlank { "/" }
    }

    private fun encodeObjectKey(key: String): String {
        return key.split('/').joinToString("/") { encodePathSegment(it) }
    }

    private fun encodePathSegment(value: String): String {
        return value.toByteArray(StandardCharsets.UTF_8).joinToString("") { byte ->
            val ch = byte.toInt().toChar()
            if ((ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch in listOf('-', '_', '.', '~')) {
                ch.toString()
            } else {
                "%${"%02X".format(byte)}"
            }
        }
    }

    private fun awsEncode(value: String): String {
        return encodePathSegment(value)
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(input.toByteArray(UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    private fun hmacSha256(key: ByteArray, value: String): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(value.toByteArray(UTF_8))
    }

    private fun hmacSha256Hex(key: ByteArray, value: String): String {
        return hmacSha256(key, value).joinToString("") { "%02x".format(it) }
    }

    private fun signingKey(secretKey: String, dateStamp: String, region: String): ByteArray {
        val kDate = hmacSha256(("AWS4$secretKey").toByteArray(UTF_8), dateStamp)
        val kRegion = hmacSha256(kDate, region)
        val kService = hmacSha256(kRegion, "s3")
        return hmacSha256(kService, "aws4_request")
    }

    private fun parseListBucketKeys(xml: String): List<String> {
        val builder = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        val document = builder.parse(ByteArrayInputStream(xml.toByteArray(StandardCharsets.UTF_8)))
        val keys = ArrayList<String>()
        val contents = document.getElementsByTagName("Contents")
        for (index in 0 until contents.length) {
            val contentNode = contents.item(index)
            val children = contentNode.childNodes
            for (childIndex in 0 until children.length) {
                val child = children.item(childIndex)
                if (child.nodeName == "Key") {
                    val key = child.textContent?.trim()
                    if (!key.isNullOrBlank()) {
                        keys += key
                    }
                }
            }
        }
        return keys
    }

    private fun parseScalarValue(raw: String): String {
        if (raw.length >= 2 && raw.startsWith("'") && raw.endsWith("'")) {
            return raw.substring(1, raw.length - 1).replace("''", "'")
        }
        return raw
    }

    private fun HttpStatusCode.isSuccessStatus(): Boolean = value in 200..299
}

data class S3KitDefinition(
    val id: String,
    val displayName: String,
    val items: List<S3KitItem>,
)

data class S3KitItem(
    val slot: S3KitSlot,
    val itemId: String,
    val count: Int,
    val nbt: String?,
)

sealed class S3KitSlot {
    data class Hotbar(val index: Int) : S3KitSlot()
    data class Inventory(val index: Int) : S3KitSlot()
    data class Armor(val slot: S3ArmorSlot) : S3KitSlot()

    fun serialized(): String {
        return when (this) {
            is Hotbar -> "hotbar.$index"
            is Inventory -> "inventory.$index"
            is Armor -> "armor.${slot.serialized}"
        }
    }

    companion object {
        fun parse(raw: String): S3KitSlot {
            return when {
                raw.startsWith("hotbar.") -> Hotbar(raw.removePrefix("hotbar.").toInt())
                raw.startsWith("inventory.") -> Inventory(raw.removePrefix("inventory.").toInt())
                raw.startsWith("armor.") -> Armor(S3ArmorSlot.parse(raw.removePrefix("armor.")))
                else -> error("Unknown S3 kit slot '$raw'")
            }
        }
    }
}

enum class S3ArmorSlot(val serialized: String) {
    HEAD("head"),
    CHEST("chest"),
    LEGS("legs"),
    FEET("feet");

    companion object {
        fun parse(raw: String): S3ArmorSlot {
            return entries.firstOrNull { it.serialized == raw }
                ?: error("Unknown armor slot '$raw'")
        }
    }
}
