package ru.lavafrai.svogame.score.blocks

import net.minecraft.core.BlockPos
import net.minecraft.core.Direction
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.MenuProvider
import net.minecraft.world.item.context.BlockPlaceContext
import net.minecraft.world.level.BlockGetter
import net.minecraft.world.level.Level
import net.minecraft.world.level.block.Block
import net.minecraft.world.level.block.EntityBlock
import net.minecraft.world.level.block.SoundType
import net.minecraft.world.level.block.entity.BlockEntity
import net.minecraft.world.level.block.state.BlockState
import net.minecraft.world.level.block.state.StateDefinition
import net.minecraft.world.level.block.state.properties.BlockStateProperties
import net.minecraft.world.level.block.state.properties.DirectionProperty
import net.minecraft.world.level.material.MapColor
import net.minecraft.world.level.block.Mirror
import net.minecraft.world.level.block.Rotation
import net.minecraftforge.network.NetworkHooks
import net.minecraft.world.phys.shapes.CollisionContext
import net.minecraft.world.phys.shapes.Shapes
import net.minecraft.world.phys.shapes.VoxelShape
import net.minecraft.world.entity.player.Player
import net.minecraft.world.level.block.state.BlockBehaviour
import net.minecraft.world.phys.BlockHitResult

class SvoShopBlock:
    Block(
    BlockBehaviour.Properties.of()
        .mapColor(MapColor.METAL)
        .strength(3.0f)
        .sound(SoundType.METAL)
    ), EntityBlock
{
    companion object {
        val FACING: DirectionProperty = BlockStateProperties.HORIZONTAL_FACING

        private val SHAPE_BASE = Shapes.box(0.0, 0.0, 0.0, 1.0, 2.0 / 16.0, 1.0)
        private val SHAPE_FRONT_N = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 0.0, 1.0, 1.0, 2.0 / 16.0))
        private val SHAPE_FRONT_S = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 14.0 / 16.0, 1.0, 1.0, 1.0))
        private val SHAPE_FRONT_W = Shapes.or(SHAPE_BASE, Shapes.box(0.0, 2.0 / 16.0, 0.0, 2.0 / 16.0, 1.0, 1.0))
        private val SHAPE_FRONT_E = Shapes.or(SHAPE_BASE, Shapes.box(14.0 / 16.0, 2.0 / 16.0, 0.0, 1.0, 1.0, 1.0))
    }

    init {
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH))
    }

    override fun newBlockEntity(pPos: BlockPos, pState: BlockState): BlockEntity {
        return SvoShopBlockEntity(pPos, pState)
    }

    override fun getStateForPlacement(context: BlockPlaceContext): BlockState {
        return defaultBlockState().setValue(FACING, context.horizontalDirection)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun rotate(state: BlockState, rotation: Rotation): BlockState {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun mirror(state: BlockState, mirror: Mirror): BlockState {
        return rotate(state, mirror.getRotation(state.getValue(FACING)))
    }

    override fun createBlockStateDefinition(builder: StateDefinition.Builder<Block, BlockState>) {
        builder.add(FACING)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun use(
        pState: BlockState,
        pLevel: Level,
        pPos: BlockPos,
        pPlayer: Player,
        pHand: InteractionHand,
        pHit: BlockHitResult
    ): InteractionResult {
        if (!pLevel.isClientSide) {
            val blockEntity = pLevel.getBlockEntity(pPos)
            if (blockEntity is SvoShopBlockEntity && pPlayer is ServerPlayer) {
                // Синхронизируем контент магазина перед открытием GUI
                // Это гарантирует, что игрок видит актуальные вкладки (например, после смены команды)
                blockEntity.syncShopContentToPlayer(pPlayer)
                NetworkHooks.openScreen(pPlayer, blockEntity as MenuProvider, pPos)
            }
        }
        return InteractionResult.SUCCESS
    }

    @Deprecated("Deprecated in Java")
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
