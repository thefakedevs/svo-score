package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopClientState

class SvoBalanceHudVisibilityPacket(val visible: Boolean) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SvoBalanceHudVisibilityPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "svo_balance_hud_visibility"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SvoBalanceHudVisibilityPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: SvoBalanceHudVisibilityPacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeBoolean(packet.visible)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): SvoBalanceHudVisibilityPacket {
            return SvoBalanceHudVisibilityPacket(buffer.readBoolean())
        }

        fun handle(packet: SvoBalanceHudVisibilityPacket, ctx: IPayloadContext) {
            SvoShopClientState.balanceHudVisible = packet.visible
        }
    }
}
