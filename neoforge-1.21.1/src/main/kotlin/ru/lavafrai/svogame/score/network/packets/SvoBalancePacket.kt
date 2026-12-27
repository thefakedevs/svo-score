package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState

class SvoBalancePacket(val balance: Int) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SvoBalancePacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "svo_balance"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SvoBalancePacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: SvoBalancePacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeInt(packet.balance)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): SvoBalancePacket {
            return SvoBalancePacket(buffer.readInt())
        }

        fun handle(packet: SvoBalancePacket, ctx: IPayloadContext) {
            SvoShopClientState.latestBalance = packet.balance
        }
    }
}
