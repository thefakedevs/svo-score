package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.world.phys.Vec3
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.client.CasinoOpeningLookController

class CasinoOpeningLookPacket(
    val target: Vec3,
) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<CasinoOpeningLookPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "casino_opening_look"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, CasinoOpeningLookPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: CasinoOpeningLookPacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeDouble(packet.target.x)
            buffer.writeDouble(packet.target.y)
            buffer.writeDouble(packet.target.z)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): CasinoOpeningLookPacket {
            return CasinoOpeningLookPacket(
                target = Vec3(buffer.readDouble(), buffer.readDouble(), buffer.readDouble()),
            )
        }

        fun handle(packet: CasinoOpeningLookPacket, ctx: IPayloadContext) {
            CasinoOpeningLookController.lookAt(packet.target)
        }
    }
}
