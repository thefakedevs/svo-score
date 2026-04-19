package ru.lavafrai.svogame.score.blocks

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.DirectionProperty
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraft.world.phys.BlockHitResult
import net.minecraftforge.network.NetworkHooks
import ru.lavafrai.svogame.score.shop.CasinoOpeningService

class CasinoBlock : Block(
    BlockBehaviour.Properties.of()
        .mapColor(MapColor.METAL)
        .strength(3.0f)
        .sound(SoundType.METAL)
), EntityBlock {
    companion object {
        val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING

        private val SHAPE_FRONT_N = Shapes.box(0.1, 0.0, 0.2, 0.9, 1.5, 1.0)
        private val SHAPE_FRONT_S = Shapes.box(0.1, 0.0, 0.0, 0.9, 1.5, 0.8)
        private val SHAPE_FRONT_W = Shapes.box(0.2, 0.0, 0.1, 1.0, 1.5, 0.9)
        private val SHAPE_FRONT_E = Shapes.box(0.0, 0.0, 0.1, 0.8, 1.5, 0.9)
    }

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity = CasinoBlockEntity(pos, state)

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState {
        return defaultBlockState().setValue(FACING, context.horizontalDirection.opposite)
    }

    @Suppress("DEPRECATION")
    override fun rotate(state: BlockState, rotation: Rotation): BlockState {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
    }

    @Suppress("DEPRECATION")
    override fun mirror(state: BlockState, mirror: Mirror): BlockState {
        return rotate(state, mirror.getRotation(state.getValue(FACING)))
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun use(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hand: InteractionHand,
        hit: BlockHitResult,
    ): InteractionResult {
        if (!level.isClientSide) {
            val blockEntity = level.getBlockEntity(pos)
            if (blockEntity is CasinoBlockEntity && player is ServerPlayer) {
                if (CasinoOpeningService.isOpening(player.serverLevel(), pos)) {
                    player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.svoshop.casino.busy_opening"), true)
                    return InteractionResult.SUCCESS
                }
                NetworkHooks.openScreen(player, blockEntity as MenuProvider, pos)
            }
        }
        return InteractionResult.SUCCESS
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    @Suppress("DEPRECATION")
    override fun getShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape {
        return when (state.getValue(FACING)) {
            Direction.NORTH -> SHAPE_FRONT_N
            Direction.SOUTH -> SHAPE_FRONT_S
            Direction.WEST -> SHAPE_FRONT_W
            Direction.EAST -> SHAPE_FRONT_E
            else -> SHAPE_FRONT_N
        }
    }
}
