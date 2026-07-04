package ru.lavafrai.svogame.score.config

import net.minecraftforge.common.ForgeConfigSpec

object SvoShopCommonConfig {
    private val builder = ForgeConfigSpec.Builder()

    private val s3Section = builder
        .comment("S3-backed kit storage settings")
        .push("s3")

    val endpoint: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 endpoint, for example https://s3.amazonaws.com or https://storage.your-provider.net")
        .define("endpoint", "")

    val bucket: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 bucket name that stores skin PNG files")
        .define("bucket", "")

    val kitsPrefix: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("Optional bucket prefix (subfolder)")
        .define("kitsPrefix", "gunskins")

    val region: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("AWS region used for Signature V4, for example eu-central-1")
        .define("region", "us-east-1")

    val accessKey: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 access key id")
        .define("accessKey", "")

    val secretKey: ForgeConfigSpec.ConfigValue<String> = s3Section
        .comment("S3 secret access key")
        .define("secretKey", "")

    init {
        builder.pop()
    }

    private val backendSection = builder
        .comment("Backend-backed player inventory integration settings")
        .push("backend")

    val backendBaseUrl: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Backend base URL, for example https://auth.svocraft.xyz")
        .define("baseUrl", "")

    val backendToken: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Backend bearer token used for admin inventory requests")
        .define("token", "")

    val backendUserIdSource: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Player identifier passed as {user_id}: uuid or name")
        .define("userIdSource", "uuid")

    val backendRefreshIntervalSeconds: ForgeConfigSpec.IntValue = backendSection
        .comment("How often open shop sessions are refreshed while backend integration is enabled")
        .defineInRange("refreshIntervalSeconds", 20, 1, 3600)

    val backendAssetRefreshIntervalSeconds: ForgeConfigSpec.IntValue = backendSection
        .comment("How often backend asset definitions cache is refreshed")
        .defineInRange("assetRefreshIntervalSeconds", 300, 10, 86400)

    val backendAssetImageRefreshIntervalSeconds: ForgeConfigSpec.IntValue = backendSection
        .comment("How often backend asset image links are refreshed")
        .defineInRange("assetImageRefreshIntervalSeconds", 300, 10, 86400)

    val backendKitsTabName: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Shop tab title for backend-provided S3 kits")
        .define("kitsTabName", "Kits")

    val backendKitsTabIcon: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Shop tab icon item id for backend-provided S3 kits")
        .define("kitsTabIcon", "minecraft:ender_chest")

    val backendKitsDisplayItem: ForgeConfigSpec.ConfigValue<String> = backendSection
        .comment("Default displayed item id for backend-provided S3 kits")
        .define("kitsDisplayItem", "minecraft:chest")

    init {
        builder.pop()
    }

    private val casinoSection = builder
        .comment("Casino lootbox opening animation settings")
        .push("casino")

    val casinoOpeningStopDurationSeconds: ForgeConfigSpec.IntValue = casinoSection
        .comment("How long the lootbox reel slows down before revealing the reward")
        .defineInRange("openingStopDurationSeconds", 30, 1, 300)

    val casinoOpeningFeedLength: ForgeConfigSpec.IntValue = casinoSection
        .comment("How many feed entries are requested from the backend for one opening animation")
        .defineInRange("openingFeedLength", 180, 5, 1000)

    init {
        builder.pop()
    }

    private val rewardsSection = builder
        .comment("Rewards and penalties configuration")
        .push("rewards")

    val suicidePenalty: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Suicide penalty")
        .defineInRange("suicidePenalty", 10000, 0, Int.MAX_VALUE)

    val teamkillPenalty: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Teamkill penalty")
        .defineInRange("teamkillPenalty", 20000, 0, Int.MAX_VALUE)

    val fragReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Frag reward for top damager")
        .defineInRange("fragReward", 30000, 0, Int.MAX_VALUE)

    val fragFinishReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Frag finish reward")
        .defineInRange("fragFinishReward", 30000, 0, Int.MAX_VALUE)

    val fragAssistReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Frag assist reward")
        .defineInRange("fragAssistReward", 10000, 0, Int.MAX_VALUE)

    val assistPercentage: ForgeConfigSpec.DoubleValue = rewardsSection
        .comment("Minimum percentage of total damage to receive assist reward")
        .defineInRange("assistPercentage", 0.2, 0.0, 1.0)

    val carReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Car destruction reward")
        .defineInRange("carReward", 75000, 0, Int.MAX_VALUE)

    val apcReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("APC destruction reward")
        .defineInRange("apcReward", 100000, 0, Int.MAX_VALUE)

    val tankReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Tank destruction reward")
        .defineInRange("tankReward", 700000, 0, Int.MAX_VALUE)

    val artilleryReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Artillery destruction reward")
        .defineInRange("artilleryReward", 100000, 0, Int.MAX_VALUE)

    val vehicleHelicopterReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Transport helicopter destruction reward")
        .defineInRange("vehicleHelicopterReward", 250000, 0, Int.MAX_VALUE)

    val helicopterReward: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Attack helicopter destruction reward")
        .defineInRange("helicopterReward", 700000, 0, Int.MAX_VALUE)

    val startBonus: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Start bonus")
        .defineInRange("startBonus", 200000, 0, Int.MAX_VALUE)

    val attackRewardMultiplierNumerator: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Numerator for the attacker reward multiplier")
        .defineInRange("attackRewardMultiplierNumerator", 12, 0, Int.MAX_VALUE)

    val attackRewardMultiplierDenominator: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Denominator for the attacker reward multiplier")
        .defineInRange("attackRewardMultiplierDenominator", 10, 1, Int.MAX_VALUE)

    val attackPassiveIncome: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Passive income reward for attackers")
        .defineInRange("attackPassiveIncome", 25000, 0, Int.MAX_VALUE)

    val attackPassiveIncomeIntervalMinutes: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Passive income interval for attackers in minutes")
        .defineInRange("attackPassiveIncomeIntervalMinutes", 4, 1, 60)

    val rewardCooldownSeconds: ForgeConfigSpec.IntValue = rewardsSection
        .comment("Cooldown duration in seconds for getting reward for the same entity")
        .defineInRange("rewardCooldownSeconds", 5, 0, 3600)

    @Suppress("UNCHECKED_CAST")
    val vehicleRewardOverrides: ForgeConfigSpec.ConfigValue<List<String>> = rewardsSection
        .comment(
            "Per-entity vehicle reward overrides. Each entry is \"entity_id=reward\",",
            "for example \"vvp:puma=100000\". If an entity matches, its reward",
            "takes priority over the category-based reward (carReward, tankReward, etc)."
        )
        .defineListAllowEmpty("vehicleRewardOverrides", listOf("vvp:puma=100000")) { value ->
            value is String
        } as ForgeConfigSpec.ConfigValue<List<String>>

    init {
        builder.pop()
    }

    val SPEC: ForgeConfigSpec = builder.build()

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

    fun rewardsSnapshot(): RewardsSettings {
        val overridesMap = vehicleRewardOverrides.get()
            .mapNotNull { entry ->
                val parts = entry.split('=', limit = 2)
                if (parts.size == 2) {
                    val entityId = parts[0].trim()
                    val reward = parts[1].trim().toIntOrNull()
                    if (entityId.isNotBlank() && reward != null) entityId to reward else null
                } else null
            }
            .toMap()

        return RewardsSettings(
            suicidePenalty = suicidePenalty.get(),
            teamkillPenalty = teamkillPenalty.get(),
            fragReward = fragReward.get(),
            fragFinishReward = fragFinishReward.get(),
            fragAssistReward = fragAssistReward.get(),
            assistPercentage = assistPercentage.get(),
            carReward = carReward.get(),
            apcReward = apcReward.get(),
            tankReward = tankReward.get(),
            artilleryReward = artilleryReward.get(),
            vehicleHelicopterReward = vehicleHelicopterReward.get(),
            helicopterReward = helicopterReward.get(),
            startBonus = startBonus.get(),
            attackRewardMultiplierNumerator = attackRewardMultiplierNumerator.get(),
            attackRewardMultiplierDenominator = attackRewardMultiplierDenominator.get(),
            attackPassiveIncome = attackPassiveIncome.get(),
            attackPassiveIncomeIntervalMs = attackPassiveIncomeIntervalMinutes.get().toLong() * 60L * 1000L,
            rewardCooldownMs = rewardCooldownSeconds.get().toLong() * 1000L,
            vehicleRewardOverrides = overridesMap,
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

data class RewardsSettings(
    val suicidePenalty: Int,
    val teamkillPenalty: Int,
    val fragReward: Int,
    val fragFinishReward: Int,
    val fragAssistReward: Int,
    val assistPercentage: Double,
    val carReward: Int,
    val apcReward: Int,
    val tankReward: Int,
    val artilleryReward: Int,
    val vehicleHelicopterReward: Int,
    val helicopterReward: Int,
    val startBonus: Int,
    val attackRewardMultiplierNumerator: Int,
    val attackRewardMultiplierDenominator: Int,
    val attackPassiveIncome: Int,
    val attackPassiveIncomeIntervalMs: Long,
    val rewardCooldownMs: Long,
    val vehicleRewardOverrides: Map<String, Int> = emptyMap(),
)
