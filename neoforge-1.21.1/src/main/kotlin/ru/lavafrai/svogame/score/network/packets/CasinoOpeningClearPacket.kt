package ru.lavafrai.svogame.score.network.packets

import net.minecraft.core.BlockPos
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.resources.ResourceLocation
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.client.CasinoOpeningClientState

class CasinoOpeningClearPacket(
    val dimension: ResourceLocation,
    val pos: BlockPos,
) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<CasinoOpeningClearPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "casino_opening_clear"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, CasinoOpeningClearPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: CasinoOpeningClearPacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeResourceLocation(packet.dimension)
            buffer.writeBlockPos(packet.pos)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): CasinoOpeningClearPacket {
            return CasinoOpeningClearPacket(buffer.readResourceLocation(), buffer.readBlockPos())
        }

        fun handle(packet: CasinoOpeningClearPacket, ctx: IPayloadContext) {
            CasinoOpeningClientState.clear(packet.dimension, packet.pos)
        }
    }
}
