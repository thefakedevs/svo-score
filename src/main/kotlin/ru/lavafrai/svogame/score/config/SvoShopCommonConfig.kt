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
