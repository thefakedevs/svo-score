package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.SvoShopMenu

class SvoShopActionPacket(
    private val tabIndex: Int,
    private val pageIndex: Int,
) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<SvoShopActionPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "svo_shop_action"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SvoShopActionPacket> = StreamCodec.ofMember(::encode, ::decode)

        fun encode(packet: SvoShopActionPacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeInt(packet.tabIndex)
            buffer.writeInt(packet.pageIndex)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): SvoShopActionPacket {
            return SvoShopActionPacket(buffer.readInt(), buffer.readInt())
        }

        fun handle(packet: SvoShopActionPacket, ctx: IPayloadContext) {
            if (!SvoShopMod.serverEnabled) return
            val menu = ctx.player().containerMenu as? SvoShopMenu ?: return
            menu.handleViewAction(packet.tabIndex, packet.pageIndex)
        }
    }
}
