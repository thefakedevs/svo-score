package ru.lavafrai.svogame.score.config

import net.neoforged.neoforge.common.ModConfigSpec

object SvoShopCommonConfig {
    private val builder = ModConfigSpec.Builder()

    val serverEnabled = builder
        .comment("Enable the shop, casino, rewards, commands and balance HUD on this server. Requires restart.")
        .define("serverEnabled", true)

    val offerLoadoutsOnRespawn = builder
        .comment("Offer the previous purchases and saved loadout after death on this game server. Requires serverEnabled.")
        .define("offerLoadoutsOnRespawn", false)

    private val s3Section = builder
        .comment("S3-backed kit storage settings")
        .push("s3")

    val endpoint: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 endpoint, for example https://s3.amazonaws.com or https://storage.your-provider.net")
        .define("endpoint", "")

    val bucket: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 bucket name that stores skin PNG files")
        .define("bucket", "")

    val kitsPrefix: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("Optional bucket prefix (subfolder)")
        .define("kitsPrefix", "gunskins")

    val region: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("AWS region used for Signature V4, for example eu-central-1")
        .define("region", "us-east-1")

    val accessKey: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 access key id")
        .define("accessKey", "")

    val secretKey: ModConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 secret access key")
        .define("secretKey", "")

    init {
        builder.pop()
    }

    private val backendSection = builder
        .comment("Backend-backed player inventory integration settings")
        .push("backend")

    val backendBaseUrl: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Backend base URL, for example https://auth.svocraft.xyz")
        .define("baseUrl", "")

    val backendToken: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Backend bearer token used for admin inventory requests")
        .define("token", "")

    val backendUserIdSource: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Player identifier passed as {user_id}: uuid or name")
        .define("userIdSource", "uuid")

    val backendRefreshIntervalSeconds: ModConfigSpec.IntValue = backendSection
        .comment("How often open shop sessions are refreshed while backend integration is enabled")
        .defineInRange("refreshIntervalSeconds", 20, 1, 3600)

    val backendAssetRefreshIntervalSeconds: ModConfigSpec.IntValue = backendSection
        .comment("How often backend asset definitions cache is refreshed")
        .defineInRange("assetRefreshIntervalSeconds", 300, 10, 86400)

    val backendAssetImageRefreshIntervalSeconds: ModConfigSpec.IntValue = backendSection
        .comment("How often backend asset image links are refreshed")
        .defineInRange("assetImageRefreshIntervalSeconds", 300, 10, 86400)

    val backendKitsTabName: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Shop tab title for backend-provided S3 kits")
        .define("kitsTabName", "Kits")

    val backendKitsTabIcon: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Shop tab icon item id for backend-provided S3 kits")
        .define("kitsTabIcon", "minecraft:ender_chest")

    val backendKitsDisplayItem: ModConfigSpec.ConfigValue<String> = backendSection
        .comment("Default displayed item id for backend-provided S3 kits")
        .define("kitsDisplayItem", "minecraft:chest")

    init {
        builder.pop()
    }

    private val casinoSection = builder
        .comment("Casino lootbox opening animation settings")
        .push("casino")

    val casinoOpeningStopDurationSeconds: ModConfigSpec.IntValue = casinoSection
        .comment("How long the lootbox reel slows down before revealing the reward")
        .defineInRange("openingStopDurationSeconds", 30, 1, 300)

    val casinoOpeningFeedLength: ModConfigSpec.IntValue = casinoSection
        .comment("How many feed entries are requested from the backend for one opening animation")
        .defineInRange("openingFeedLength", 180, 5, 1000)

    init {
        builder.pop()
    }

    private val rewardsSection = builder
        .comment("Match rewards. Set an amount to zero to disable that reward.")
        .push("rewards")

    val fragReward: ModConfigSpec.IntValue = rewardsSection
        .comment("Reward paid once to the killer for a qualifying player kill")
        .defineInRange("fragReward", 30000, 0, Int.MAX_VALUE)

    val triggerReward: ModConfigSpec.IntValue = rewardsSection
        .comment("Trigger only. Full uninterrupted interval inside the moving square.")
        .defineInRange("triggerReward", 2000, 0, Int.MAX_VALUE)

    val triggerAreaReward: ModConfigSpec.IntValue = rewardsSection
        .comment("Trigger only. Full interval inside the hot zone, at least one tick outside the moving square.")
        .defineInRange("triggerAreaReward", 200, 0, Int.MAX_VALUE)

    val teamkillPenalty: ModConfigSpec.IntValue = rewardsSection
        .comment("Trigger only. Transfer from killer to teammate. The killer can go into debt.")
        .defineInRange("teamkillPenalty", 20000, 0, Int.MAX_VALUE)

    val zoneReward: ModConfigSpec.IntValue = rewardsSection
        .comment("Legacy presence event reward, not used by Trigger")
        .defineInRange("zoneReward", 25000, 0, Int.MAX_VALUE)

    val zoneIntervalSeconds: ModConfigSpec.IntValue = rewardsSection
        .comment("Legacy presence event interval. Trigger uses trigger.payoutSeconds in svo_game_config.json.")
        .defineInRange("zoneIntervalSeconds", 240, 1, 86400)

    init {
        builder.pop()
    }

    val SPEC: ModConfigSpec = builder.build()

    fun snapshot(): S3Settings {
        return S3Settings(
            endpoint = endpoint.get().trim(),
            bucket = bucket.get().trim(),
            kitsPrefix = kitsPrefix.get().trim(),
            region = region.get().trim(),
            accessKey = accessKey.get().trim(),
            secretKey = secretKey.get().trim(),
        )
    }

    fun backendSnapshot(): BackendSettings {
        return BackendSettings(
            baseUrl = backendBaseUrl.get().trim().trimEnd('/'),
            token = backendToken.get().trim(),
            userIdSource = backendUserIdSource.get().trim().lowercase(),
            refreshIntervalSeconds = backendRefreshIntervalSeconds.get(),
            assetRefreshIntervalSeconds = backendAssetRefreshIntervalSeconds.get(),
            assetImageRefreshIntervalSeconds = backendAssetImageRefreshIntervalSeconds.get(),
            kitsTabName = backendKitsTabName.get().trim().ifBlank { "Kits" },
            kitsTabIcon = backendKitsTabIcon.get().trim().ifBlank { "minecraft:ender_chest" },
            kitsDisplayItem = backendKitsDisplayItem.get().trim().ifBlank { "minecraft:chest" },
        )
    }

    fun casinoSnapshot(): CasinoSettings {
        return CasinoSettings(
            openingStopDurationMillis = casinoOpeningStopDurationSeconds.get().toLong() * 1000L,
            openingFeedLength = casinoOpeningFeedLength.get(),
        )
    }
}

data class S3Settings(
    val endpoint: String,
    val bucket: String,
    val kitsPrefix: String,
    val region: String,
    val accessKey: String,
    val secretKey: String,
) {
    fun isEnabled(): Boolean {
        return endpoint.isNotBlank() &&
            bucket.isNotBlank() &&
            region.isNotBlank() &&
            accessKey.isNotBlank() &&
            secretKey.isNotBlank()
    }
}

data class BackendSettings(
    val baseUrl: String,
    val token: String,
    val userIdSource: String,
    val refreshIntervalSeconds: Int,
    val assetRefreshIntervalSeconds: Int,
    val assetImageRefreshIntervalSeconds: Int,
    val kitsTabName: String,
    val kitsTabIcon: String,
    val kitsDisplayItem: String,
) {
    fun isEnabled(): Boolean {
        return baseUrl.isNotBlank() && token.isNotBlank()
    }
}

data class CasinoSettings(
    val openingStopDurationMillis: Long,
    val openingFeedLength: Int,
)
