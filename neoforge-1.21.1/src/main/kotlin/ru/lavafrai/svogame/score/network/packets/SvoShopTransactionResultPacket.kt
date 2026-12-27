package ru.lavafrai.svogame.score.network.packets

import net.minecraft.client.Minecraft
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.ShopTransactionResult
import ru.lavafrai.svogame.score.gui.SvoShopScreen

class SvoShopTransactionResultPacket(val result: ShopTransactionResult) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SvoShopTransactionResultPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "svo_shop_transaction_result"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SvoShopTransactionResultPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: SvoShopTransactionResultPacket, buffer: RegistryFriendlyByteBuf) {
            when (val result = packet.result) {
                ShopTransactionResult.Success -> buffer.writeUtf("success")
                ShopTransactionResult.NotEnoughMoney -> buffer.writeUtf("not_enough_money")
                ShopTransactionResult.NoSpace -> buffer.writeUtf("no_space")
                ShopTransactionResult.PermissionDenied -> buffer.writeUtf("permission_denied")
                ShopTransactionResult.WorldNotLoaded -> buffer.writeUtf("world_not_loaded")
                ShopTransactionResult.EntitySpawnFailed -> buffer.writeUtf("entity_spawn_failed")
                ShopTransactionResult.KitUnavailable -> buffer.writeUtf("kit_unavailable")
                is ShopTransactionResult.KitStoredForLater -> {
                    buffer.writeUtf("kit_overflow")
                    buffer.writeInt(result.leftoverItems)
                }
                is ShopTransactionResult.GenericFailure -> {
                    buffer.writeUtf("generic_failure")
                    buffer.writeUtf(result.translationKey)
                    buffer.writeInt(result.args.size)
                    result.args.forEach(buffer::writeUtf)
                }
                is ShopTransactionResult.EntitySpawned -> {
                    buffer.writeUtf("entity_spawned")
                    buffer.writeUtf(result.platformName)
                    buffer.writeUtf(result.entityName)
                }
                is ShopTransactionResult.SpawnPlatformOccupied -> {
                    buffer.writeUtf("spawn_platform_occupied")
                    buffer.writeInt(result.categories.size)
                    result.categories.forEach(buffer::writeUtf)
                }
                is ShopTransactionResult.NoSpawnPlatforms -> {
                    buffer.writeUtf("no_spawn_platforms")
                    buffer.writeInt(result.categories.size)
                    result.categories.forEach(buffer::writeUtf)
                }
            }
        }

        fun decode(buffer: RegistryFriendlyByteBuf): SvoShopTransactionResultPacket {
            val type = buffer.readUtf()
            val result = when (type) {
                "success" -> ShopTransactionResult.Success
                "not_enough_money" -> ShopTransactionResult.NotEnoughMoney
                "no_space" -> ShopTransactionResult.NoSpace
                "permission_denied" -> ShopTransactionResult.PermissionDenied
                "world_not_loaded" -> ShopTransactionResult.WorldNotLoaded
                "entity_spawn_failed" -> ShopTransactionResult.EntitySpawnFailed
                "kit_unavailable" -> ShopTransactionResult.KitUnavailable
                "kit_overflow" -> ShopTransactionResult.KitStoredForLater(buffer.readInt())
                "generic_failure" -> ShopTransactionResult.GenericFailure(
                    translationKey = buffer.readUtf(),
                    args = List(buffer.readInt()) { buffer.readUtf() },
                )
                "entity_spawned" -> ShopTransactionResult.EntitySpawned(buffer.readUtf(), buffer.readUtf())
                "spawn_platform_occupied" -> ShopTransactionResult.SpawnPlatformOccupied(List(buffer.readInt()) { buffer.readUtf() })
                "no_spawn_platforms" -> ShopTransactionResult.NoSpawnPlatforms(List(buffer.readInt()) { buffer.readUtf() })
                else -> ShopTransactionResult.GenericFailure("gui.svoshop.shop.transaction.unknown", listOf(type))
            }
            return SvoShopTransactionResultPacket(result)
        }

        fun handle(packet: SvoShopTransactionResultPacket, ctx: IPayloadContext) {
            val screen = Minecraft.getInstance().screen as? SvoShopScreen ?: return
            screen.handleTransactionResult(packet.result)
        }
    }
}
