package ru.lavafrai.svogame.score.config

import net.neoforged.neoforge.common.ModConfigSpec

object SvoShopClientConfig {
    private val builder = ModConfigSpec.Builder()
    val showOnRespawn = builder
        .comment("Show quick purchases after respawn when offered by the server.")
        .define("showOnRespawn", true)
    val spec: ModConfigSpec = builder.build()

    fun setVisible(visible: Boolean) {
        showOnRespawn.set(visible)
        spec.save()
    }
}
