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

        private val SHAPE_NORTH = Shapes.or(
            Shapes.box(0.125, 0.0, 0.1875, 0.875, 0.25, 1.0),
            Shapes.box(0.125, 0.25, 0.1875, 0.875, 0.8125, 1.0),
            Shapes.box(0.125, 0.8125, 0.5625, 0.875, 1.625, 1.0),
            Shapes.box(0.125, 0.8125, 0.125, 0.875, 0.9375, 0.5625),
            Shapes.box(0.125, 0.75, 0.3125, 0.875, 1.5625, 0.75),
        )
        private val SHAPE_SOUTH = Shapes.or(
            Shapes.box(0.125, 0.0, 0.0, 0.875, 0.25, 0.8125),
            Shapes.box(0.125, 0.25, 0.0, 0.875, 0.8125, 0.8125),
            Shapes.box(0.125, 0.8125, 0.0, 0.875, 1.625, 0.4375),
            Shapes.box(0.125, 0.8125, 0.4375, 0.875, 0.9375, 0.875),
            Shapes.box(0.125, 0.75, 0.25, 0.875, 1.5625, 0.6875),
        )
        private val SHAPE_WEST = Shapes.or(
            Shapes.box(0.1875, 0.0, 0.125, 1.0, 0.25, 0.875),
            Shapes.box(0.1875, 0.25, 0.125, 1.0, 0.8125, 0.875),
            Shapes.box(0.5625, 0.8125, 0.125, 1.0, 1.625, 0.875),
            Shapes.box(0.125, 0.8125, 0.125, 0.5625, 0.9375, 0.875),
            Shapes.box(0.3125, 0.75, 0.125, 0.75, 1.5625, 0.875),
        )
        private val SHAPE_EAST = Shapes.or(
            Shapes.box(0.0, 0.0, 0.125, 0.8125, 0.25, 0.875),
            Shapes.box(0.0, 0.25, 0.125, 0.8125, 0.8125, 0.875),
            Shapes.box(0.0, 0.8125, 0.125, 0.4375, 1.625, 0.875),
            Shapes.box(0.4375, 0.8125, 0.125, 0.875, 0.9375, 0.875),
            Shapes.box(0.25, 0.75, 0.125, 0.6875, 1.5625, 0.875),
        )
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
            Direction.NORTH -> SHAPE_NORTH
            Direction.SOUTH -> SHAPE_SOUTH
            Direction.WEST -> SHAPE_WEST
            Direction.EAST -> SHAPE_EAST
            else -> SHAPE_NORTH
        }
    }

    @Suppress("DEPRECATION")
    override fun getCollisionShape(state: BlockState, level: BlockGetter, pos: BlockPos, context: CollisionContext): VoxelShape {
        return getShape(state, level, pos, context)
    }

    @Suppress("DEPRECATION")
    override fun getOcclusionShape(state: BlockState, level: BlockGetter, pos: BlockPos): VoxelShape {
        return Shapes.empty()
    }
}
