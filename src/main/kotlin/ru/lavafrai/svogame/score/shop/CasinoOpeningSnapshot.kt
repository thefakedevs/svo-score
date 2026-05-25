package ru.lavafrai.svogame.score.shop

import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack

data class CasinoOpeningSnapshot(
    val dimension: ResourceLocation,
    val pos: BlockPos,
    val version: Long,
    val phase: CasinoOpeningPhase,
    val openerName: Component,
    val serverTimeMillis: Long,
    val startedAtMillis: Long,
    val resultAtMillis: Long,
    val revealAtMillis: Long,
    val stopDurationMillis: Long,
    val fadeAtMillis: Long,
    val endsAtMillis: Long,
    val reelItems: List<CasinoOpeningReelItem>,
    val winnerIndex: Int,
    val result: CasinoOpeningResultDisplay?,
)

enum class CasinoOpeningPhase {
    SPINNING,
    STOPPING,
    REVEAL,
    FADING,
}

data class CasinoOpeningReelItem(
    val icon: ItemStack,
    val name: Component,
    val rarity: String? = null,
    val amount: Int? = null,
)

data class CasinoOpeningResultDisplay(
    val icon: ItemStack,
    val name: Component,
    val rarity: String?,
    val duplicateText: Component?,
    val compensationText: Component?,
)
