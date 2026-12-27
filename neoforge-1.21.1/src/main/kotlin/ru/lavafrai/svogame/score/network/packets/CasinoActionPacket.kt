package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.gui.CasinoMenu

class CasinoActionPacket(
    private val action: Int,
    private val pageIndex: Int,
    private val slotIndex: Int,
) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<CasinoActionPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "casino_action"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, CasinoActionPacket> = StreamCodec.ofMember(::encode, ::decode)

        const val PAGE = 0
        const val BACK = 1
        const val OPEN = 2

        fun encode(packet: CasinoActionPacket, buffer: RegistryFriendlyByteBuf) {
            buffer.writeInt(packet.action)
            buffer.writeInt(packet.pageIndex)
            buffer.writeInt(packet.slotIndex)
        }

        fun decode(buffer: RegistryFriendlyByteBuf): CasinoActionPacket {
            return CasinoActionPacket(buffer.readInt(), buffer.readInt(), buffer.readInt())
        }

        fun handle(packet: CasinoActionPacket, ctx: IPayloadContext) {
            if (!SvoShopMod.serverEnabled) return
            val menu = ctx.player().containerMenu as? CasinoMenu ?: return
            when (packet.action) {
                PAGE -> menu.handlePageAction(packet.pageIndex)
                BACK -> menu.handleBackAction()
                OPEN -> menu.handleOpenAction()
            }
        }
    }
}
