package ru.lavafrai.svogame.score.client

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.logging.LogUtils
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.loading.FMLPaths
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.items.NetworkAssetIconItem
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

object ClientAssetIconCache {
    private const val MAX_RETRIES = 3
    private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024
    private const val FAILURE_COOLDOWN_MILLIS = 60_000L
    private const val DOWNLOAD_THREADS = 8
    private val retryDelaysMillis = longArrayOf(500L, 1_500L, 4_000L)
    private val logger = LogUtils.getLogger()
    private val entries = ConcurrentHashMap<String, CacheEntry>()
    private val executor = Executors.newFixedThreadPool(DOWNLOAD_THREADS) { task ->
        Thread(task, "SvoShop Asset Icon Loader").apply { isDaemon = true }
    }
    private val httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .version(HttpClient.Version.HTTP_1_1)
        .build()
    private val cacheDir: Path = FMLPaths.GAMEDIR.get().resolve("svoshop").resolve("asset-icons")
    val loadingTexture: ResourceLocation by lazy {
        registerProceduralTexture("asset_icon_loading", 0xFF6F6F6F.toInt(), 0xFFB8B8B8.toInt())
    }
    val missingTexture: ResourceLocation by lazy {
        registerProceduralTexture("asset_icon_missing", 0xFF000000.toInt(), 0xFFFF00FF.toInt())
    }

    fun getOrSchedule(stack: ItemStack): AssetIconState {
        val request = AssetIconRequest.from(stack) ?: return AssetIconState.Failed
        val now = System.currentTimeMillis()
        val cached = entries[request.cacheKey]
        if (cached != null) {
            when (cached.state) {
                is AssetIconState.Ready -> if (cached.expiresAtMillis > now) return cached.state
                AssetIconState.Loading -> return AssetIconState.Loading
                AssetIconState.Failed -> if (cached.nextRetryAtMillis > now) return AssetIconState.Failed
            }
        }

        entries[request.cacheKey] = CacheEntry(
            state = AssetIconState.Loading,
            expiresAtMillis = now + request.ttlMillis,
            nextRetryAtMillis = 0L,
        )
        logger.info(
            "Scheduling SvoShop asset icon load: assetId='{}', url='{}', cacheKey='{}'",
            request.assetId,
            request.imageUrl,
            request.cacheKey,
        )
        scheduleLoad(request)
        return AssetIconState.Loading
    }

    fun prefetch(stack: ItemStack) {
        val request = AssetIconRequest.from(stack)
        if (request == null) {
            return
        }
        if (request.imageUrl.isBlank()) {
            logger.warn(
                "Cannot prefetch SvoShop asset icon '{}': image URL is blank",
                request.assetId,
            )
        }
        getOrSchedule(stack)
    }

    private fun scheduleLoad(request: AssetIconRequest) {
        CompletableFuture.supplyAsync({ loadImage(request) }, executor)
            .whenComplete { result, error ->
                val finalResult = if (error != null) Result.failure(error) else result
                Minecraft.getInstance().execute {
                    finalResult.fold(
                        onSuccess = { image ->
                            val location = Minecraft.getInstance().textureManager.register(
                                "svoshop_asset_icon/${request.cacheKey}",
                                DynamicTexture(image),
                            )
                            entries[request.cacheKey] = CacheEntry(
                                state = AssetIconState.Ready(location, image.width, image.height),
                                expiresAtMillis = System.currentTimeMillis() + request.ttlMillis,
                                nextRetryAtMillis = 0L,
                            )
                            logger.info(
                                "Loaded SvoShop asset icon '{}': {}x{} from '{}'",
                                request.assetId,
                                image.width,
                                image.height,
                                request.imageUrl,
                            )
                        },
                        onFailure = { loadError ->
                            logger.warn(
                                "Failed to load SvoShop asset icon '{}' from '{}': {}",
                                request.assetId,
                                request.imageUrl,
                                loadError.message ?: loadError.javaClass.simpleName,
                            )
                            entries[request.cacheKey] = CacheEntry(
                                state = AssetIconState.Failed,
                                expiresAtMillis = System.currentTimeMillis() + FAILURE_COOLDOWN_MILLIS,
                                nextRetryAtMillis = System.currentTimeMillis() + FAILURE_COOLDOWN_MILLIS,
                            )
                        },
                    )
                }
            }
    }

    private fun loadImage(request: AssetIconRequest): Result<NativeImage> = runCatching {
        if (request.imageUrl.isBlank()) {
            error("Asset icon image URL is blank")
        }

        val diskPath = cacheDir.resolve("${request.cacheKey}.png")
        if (Files.isRegularFile(diskPath) && System.currentTimeMillis() - Files.getLastModifiedTime(diskPath).toMillis() <= request.ttlMillis) {
            logger.info("Loading SvoShop asset icon '{}' from disk cache '{}'", request.assetId, diskPath)
            Files.newInputStream(diskPath).use { input -> return@runCatching NativeImage.read(input) }
        }

        var lastError: Throwable? = null
        repeat(MAX_RETRIES) { attempt ->
            try {
                logger.info(
                    "Downloading SvoShop asset icon '{}' from '{}' attempt {}/{}",
                    request.assetId,
                    request.imageUrl,
                    attempt + 1,
                    MAX_RETRIES,
                )
                val bytes = downloadBytes(request.imageUrl)
                if (bytes.size > MAX_IMAGE_BYTES) {
                    error("Asset icon image is too large: ${bytes.size} bytes")
                }
                val image = ByteArrayInputStream(bytes).use { NativeImage.read(it) }
                Files.createDirectories(cacheDir)
                runCatching { image.writeToFile(diskPath) }
                return@runCatching image
            } catch (error: Throwable) {
                lastError = error
                logger.warn(
                    "SvoShop asset icon '{}' download attempt {}/{} failed from '{}': {}",
                    request.assetId,
                    attempt + 1,
                    MAX_RETRIES,
                    request.imageUrl,
                    error.message ?: error.javaClass.simpleName,
                )
                if (attempt < MAX_RETRIES - 1) {
                    Thread.sleep(retryDelaysMillis.getOrElse(attempt) { retryDelaysMillis.last() })
                }
            }
        }
        throw lastError ?: IllegalStateException("Asset icon download failed")
    }

    private fun downloadBytes(url: String): ByteArray {
        val request = HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(8))
            .header("Accept", "image/png,image/*;q=0.9,*/*;q=0.8")
            .header("User-Agent", "SvoShop/${SvoShopMod.MODID} Minecraft asset icon loader")
            .GET()
            .build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray())
        if (response.statusCode() !in 200..299) {
            error("HTTP ${response.statusCode()} for $url")
        }
        logger.info(
            "Downloaded SvoShop asset icon bytes from '{}': status={}, bytes={}, contentType={}",
            url,
            response.statusCode(),
            response.body().size,
            response.headers().firstValue("content-type").orElse("unknown"),
        )
        return response.body()
    }

    private fun registerProceduralTexture(name: String, firstColor: Int, secondColor: Int): ResourceLocation {
        val image = NativeImage(16, 16, false)
        for (y in 0 until 16) {
            for (x in 0 until 16) {
                image.setPixelRGBA(x, y, if ((x / 4 + y / 4) % 2 == 0) firstColor else secondColor)
            }
        }
        return Minecraft.getInstance().textureManager.register(
            "${SvoShopMod.MODID}_$name",
            DynamicTexture(image),
        )
    }

    private data class CacheEntry(
        val state: AssetIconState,
        val expiresAtMillis: Long,
        val nextRetryAtMillis: Long,
    )

    private data class AssetIconRequest(
        val assetId: String,
        val imageUrl: String,
        val ttlMillis: Long,
        val cacheKey: String,
    ) {
        companion object {
            fun from(stack: ItemStack): AssetIconRequest? {
                val tag = NetworkAssetIconItem.iconTag(stack) ?: return null
                val assetId = tag.getString(NetworkAssetIconItem.ASSET_ID_TAG)
                val imageUrl = tag.getString(NetworkAssetIconItem.IMAGE_URL_TAG)
                val ttlSeconds = tag.getInt(NetworkAssetIconItem.CACHE_TTL_SECONDS_TAG)
                    .takeIf { it > 0 }
                    ?: NetworkAssetIconItem.DEFAULT_CACHE_TTL_SECONDS
                val source = "$assetId|$imageUrl"
                return AssetIconRequest(
                    assetId = assetId,
                    imageUrl = imageUrl,
                    ttlMillis = ttlSeconds.coerceAtLeast(10) * 1000L,
                    cacheKey = sha256(source),
                )
            }

            private fun sha256(value: String): String {
                val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
                return digest.joinToString("") { "%02x".format(it) }.take(32)
            }
        }
    }
}

sealed class AssetIconState {
    data object Loading : AssetIconState()
    data class Ready(val texture: ResourceLocation, val width: Int, val height: Int) : AssetIconState()
    data object Failed : AssetIconState()
}
