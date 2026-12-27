package ru.lavafrai.svogame.score.blocks

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import ru.lavafrai.svogame.score.SvoShopMod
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
import net.minecraft.world.phys.BlockHitResult
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape

class SvoShopBlock : Block(
    BlockBehaviour.Properties.of()
        .mapColor(MapColor.METAL)
        // The collision base spans the cell, but the keyboard leaves a gap behind it.
        // Keep the supporting block's top face visible through that gap in every rotation.
        .noOcclusion()
        .strength(3.0f)
        .sound(SoundType.METAL)
), EntityBlock {
    companion object {
        val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING
        private val SHAPE_BASE = Shapes.box(0.0, 0.0, 0.0, 1.0, 2.0 / 16.0, 1.0)
        private val SHAPE_HEIGHT = 15.0 / 16.0
        private val SHAPE_FRONT_N = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 0.0, 1.0, SHAPE_HEIGHT, 2.0 / 16.0))
        private val SHAPE_FRONT_S = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 14.0 / 16.0, 1.0, SHAPE_HEIGHT, 1.0))
        private val SHAPE_FRONT_W = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 0.0, 2.0 / 16.0, SHAPE_HEIGHT, 1.0))
        private val SHAPE_FRONT_E = Shapes.or(SHAPE_BASE, Shapes.box(14.0 / 16.0, 2.0 / 16.0, 0.0, 1.0, SHAPE_HEIGHT, 1.0))
    }

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun newBlockEntity(pos: BlockPos, state: BlockState): BlockEntity = SvoShopBlockEntity(pos, state)

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState {
        return defaultBlockState().setValue(FACING, context.horizontalDirection)
    }

    @Suppress("DEPRECATION")
    override fun rotate(state: BlockState, rotation: Rotation): BlockState {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
    }

    @Suppress("DEPRECATION")
    override fun mirror(state: BlockState, mirror: Mirror): BlockState {
        return rotate(state, mirror.getRotation(state.getValue(FACING)))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun useWithoutItem(
        state: BlockState,
        level: Level,
        pos: BlockPos,
        player: Player,
        hit: BlockHitResult,
    ): InteractionResult {
        if (!level.isClientSide) {
            if (!SvoShopMod.serverEnabled) return InteractionResult.FAIL
            val blockEntity = level.getBlockEntity(pos)
            if (blockEntity is SvoShopBlockEntity && player is ServerPlayer) {
                player.openMenu(blockEntity, pos)
            }
        }
        return InteractionResult.SUCCESS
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
