package ru.lavafrai.svogame.score.shop

import com.mojang.logging.LogUtils
import com.mojang.datafixers.util.Pair
import net.minecraft.nbt.TagParser
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.core.registries.BuiltInRegistries
import ru.lavafrai.svogame.score.items.ShopItemData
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object S3KitStorageService {
    private val logger = LogUtils.getLogger()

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
        NetworkDispatchers.scope.launch {
            try {
                ensureBucket(settings)
                val ids = safeListKitIds(settings, normalizedPrefix).toSortedSet()
                state = State.Enabled(settings, normalizedPrefix, ids)
                logger.info(
                    "Initialized SvoShop S3 kit storage: endpoint={}, bucket={}, prefix={}, kits={}",
                    settings.endpoint,
                    settings.bucket,
                    normalizedPrefix.ifBlank { "<root>" },
                    ids.size,
                )
            } catch (error: Exception) {
                state = State.Disabled
                logger.error("Failed to initialize SvoShop S3 kit storage", error)
            }
        }
    }

    fun isEnabled(): Boolean = state is State.Enabled

    fun listKitIds(): List<String> {
        val enabled = state as? State.Enabled ?: return emptyList()
        return enabled.knownKitIds.toList().sorted()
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
            if (response.statusCode == 404) {
                error("Kit '$id' was not found in S3")
            }
            if (!response.isSuccess()) {
                error("Failed to load S3 kit '$id': ${response.statusCode}. Response: ${response.body}")
            }
            parseKitYaml(id, response.body)
        }
    }

    fun deliverKitDefinition(player: ServerPlayer, definition: S3KitDefinition): Result<DeliverySummary> {
        return runCatching {
            deliverKit(player, definition)
        }
    }

    fun capturePlayerKitDefinition(player: ServerPlayer, id: String): Result<S3KitDefinition> {
        return runCatching {
            capturePlayerKit(player, id)
        }
    }

    suspend fun exportKitDefinitionSuspending(definition: S3KitDefinition): Result<ExportSummary> {
        val enabled = state as? State.Enabled ?: return Result.failure(IllegalStateException("S3 kit storage is disabled"))
        return runCatching {
            val yamlContent = renderKitYaml(definition)
            val objectKey = buildKitObjectKey(enabled.normalizedPrefix, definition.id)
            val response = performSignedRequestResponse(
                settings = enabled.settings,
                method = "PUT",
                rawPath = "/" + encodePathSegment(enabled.settings.bucket) + "/" + encodeObjectKey(objectKey),
                queryParameters = emptyMap(),
                body = yamlContent,
                contentType = "application/x-yaml; charset=utf-8",
            )
            if (!response.isSuccess()) {
                error("Failed to upload S3 kit '${definition.id}': ${response.statusCode}. Response: ${response.body}")
            }
            val refreshedIds = listKitIdsInternal(enabled.settings, enabled.normalizedPrefix).toSortedSet()
            state = enabled.copy(knownKitIds = refreshedIds)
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
        val itemId = BuiltInRegistries.ITEM.getKey(stack.item).toString()
        add(
            S3KitItem(
                slot = slot,
                itemId = itemId,
                count = stack.count.coerceAtLeast(1),
                nbt = ShopItemData.export(stack),
            )
        )
    }

    internal fun validateKit(definition: S3KitDefinition) {
        prepareKit(definition)
    }

    internal fun prepareKit(definition: S3KitDefinition): List<Pair<S3KitSlot, ItemStack>> {
        require(definition.items.isNotEmpty()) { "Empty kit '${definition.id}'" }
        return definition.items.map { entry ->
            val stack = buildItemStack(entry)
            require(!stack.isEmpty && entry.count in 1..stack.maxStackSize) { "Invalid stack of ${entry.itemId}" }
            Pair.of(entry.slot, stack)
        }
    }

    private fun deliverKit(player: ServerPlayer, definition: S3KitDefinition): DeliverySummary {
        val stacks = prepareKit(definition)
        val inventory = player.inventory
        val planned = linkedMapOf<Int, ItemStack>()
        val armor = linkedMapOf<EquipmentSlot, ItemStack>()
        val displaced = mutableListOf<ItemStack>()
        val overflow = mutableListOf<ItemStack>()
        // Reserve all requested slots before moving displaced items to empty slots.
        fun reserve(index: Int, stack: ItemStack) {
            if (inventory.items[index].isEmpty && index !in planned) planned[index] = stack
            else displaced += stack
        }
        for (entry in stacks) {
            val stack = entry.second
            when (val slot = entry.first) {
                is S3KitSlot.Hotbar -> reserve(slot.index, stack)
                is S3KitSlot.Inventory -> reserve(slot.index + Inventory.getSelectionSize(), stack)
                is S3KitSlot.Armor -> {
                    val equipment = slot.slot.equipmentSlot()
                    if (player.getItemBySlot(equipment).isEmpty && equipment !in armor) armor[equipment] = stack
                    else displaced += stack
                }
            }
        }
        for (stack in displaced) {
            val free = inventory.items.indices.firstOrNull { it !in planned && inventory.items[it].isEmpty }
            if (free == null) overflow += stack else planned[free] = stack
        }

        val summary = DeliverySummary(stacks.sumOf { it.second.count }, overflow.sumOf { it.count })
        val spawned = mutableListOf<ItemEntity>()
        // A toss can be cancelled by NeoForge. Resolve each toss on the server thread
        // before filling the inventory. No item can be picked up between these steps.
        try {
            for (stack in overflow) {
                val entity = checkNotNull(player.drop(stack, false)) { "Kit drop was cancelled" }
                spawned += entity
                check(entity.isAddedToLevel && !entity.isRemoved) { "Kit drop was not spawned" }
            }
            for ((index, stack) in planned) {
                check(inventory.items[index].isEmpty) { "Kit slot changed during delivery" }
                inventory.items[index] = stack
            }
            for ((slot, stack) in armor) {
                check(player.getItemBySlot(slot).isEmpty) { "Equipment slot changed during delivery" }
                player.setItemSlot(slot, stack)
            }
        } catch (error: Exception) {
            spawned.forEach { it.discard() }
            for ((index, stack) in planned) {
                if (inventory.items[index] === stack) inventory.items[index] = ItemStack.EMPTY
            }
            for ((slot, stack) in armor) {
                if (player.getItemBySlot(slot) === stack) player.setItemSlot(slot, ItemStack.EMPTY)
            }
            inventory.setChanged()
            throw error
        }

        // Notification failure cannot undo an already delivered kit or trigger a refund.
        inventory.setChanged()
        runCatching {
            if (armor.isNotEmpty()) player.connection.send(ClientboundSetEquipmentPacket(
                player.id, armor.map { (slot, stack) -> Pair.of(slot, stack.copy()) }
            ))
            player.inventoryMenu.broadcastChanges()
            player.containerMenu.broadcastChanges()
        }.onFailure { logger.warn("Kit '{}' delivered, inventory sync failed for {}", definition.id, player.uuid, it) }
        return summary
    }

    private fun buildItemStack(entry: S3KitItem): ItemStack {
        val item = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(entry.itemId)).orElse(null)
            ?: error("Unknown item in S3 kit '${entry.itemId}'")
        return ItemStack(item, entry.count).apply {
            if (!entry.nbt.isNullOrBlank()) {
                ShopItemData.apply(this, TagParser.parseTag(entry.nbt))
            }
        }
    }

    internal fun S3ArmorSlot.equipmentSlot(): EquipmentSlot = when (this) {
        S3ArmorSlot.HEAD -> EquipmentSlot.HEAD
        S3ArmorSlot.CHEST -> EquipmentSlot.CHEST
        S3ArmorSlot.LEGS -> EquipmentSlot.LEGS
        S3ArmorSlot.FEET -> EquipmentSlot.FEET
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
        if (probeResponse.isSuccess()) {
            return
        }
        if (probeResponse.statusCode != 404) {
            error("Could not check S3 bucket '${settings.bucket}': ${probeResponse.statusCode}. Response: ${probeResponse.body}")
        }

        val createResponse = performSignedRequestResponse(
            settings = settings,
            method = "PUT",
            rawPath = "/" + encodePathSegment(settings.bucket),
            queryParameters = emptyMap(),
        )
        if (createResponse.isSuccess() || createResponse.statusCode == 409) {
            return
        }
        error("Could not create S3 bucket '${settings.bucket}': ${createResponse.statusCode}. Response: ${createResponse.body}")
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
        if (!response.isSuccess()) {
            error("Could not list S3 kits: ${response.statusCode}")
        }

        val xml = response.body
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
    ): NetworkHttpClient.Response {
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

        return withContext(NetworkDispatchers.dispatcher) {
            NetworkHttpClient.request(
                method = method,
                url = fullUrl,
                headers = sortedHeaders.filterKeys { it != "host" } + mapOf("Authorization" to authorization),
                body = body,
                contentType = contentType,
            )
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
    data class Hotbar(val index: Int) : S3KitSlot() {
        init { require(index in 0..8) }
    }
    data class Inventory(val index: Int) : S3KitSlot() {
        init { require(index in 0..26) }
    }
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
