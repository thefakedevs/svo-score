package ru.lavafrai.svogame.score.blocks

import net.minecraft.core.BlockPos
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.material.MapColor
import net.minecraftforge.network.NetworkHooks

class SvoShopBlock : Block(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0f).sound(SoundType.METAL)), EntityBlock {

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState): BlockEntity {
        return SvoShopBlockEntity(pPos, pState)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: net.minecraft.world.phys.BlockHitResult
    ): InteractionResult {
        if (!pLevel.isClientSide) {
            val blockEntity = pLevel.getBlockEntity(pPos)
            if (blockEntity is SvoShopBlockEntity) {
                NetworkHooks.openScreen(pPlayer as ServerPlayer, blockEntity as MenuProvider, pPos)
            }
        }
        return InteractionResult.SUCCESS
    }
}

