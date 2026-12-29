package ru.lavafrai.svogame.score.network.packets

import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.network.handling.IPayloadContext
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.client.SvoShopClientEventHandler
import ru.lavafrai.svogame.score.loadout.LoadoutAction
import ru.lavafrai.svogame.score.loadout.LoadoutOffer
import ru.lavafrai.svogame.score.loadout.LoadoutService
import ru.lavafrai.svogame.score.loadout.LoadoutStatus
import ru.lavafrai.svogame.score.loadout.LoadoutView
import java.util.UUID

internal fun RegistryFriendlyByteBuf.writeLoadouts(view: LoadoutView) {
    writeUUID(view.token)
    for (offer in listOf(view.saved, view.last, view.current)) {
        writeEnum(offer.status)
        writeVarInt(offer.price)
        writeVarInt(offer.highlights.size)
        offer.highlights.forEach { writeComponent(it) }
        writeVarInt(offer.other)
        writeUtf(offer.weapon)
        writeBoolean(offer.skipped)
    }
}

internal fun RegistryFriendlyByteBuf.readLoadouts(): LoadoutView {
    fun offer(): LoadoutOffer {
        val status = readEnum(LoadoutStatus::class.java)
        val price = readVarInt()
        val size = readVarInt()
        require(size in 0..4 && price >= 0)
        return LoadoutOffer(status, price, List(size) { readComponent() }, readVarInt(), readUtf(), readBoolean())
    }
    return LoadoutView(readUUID(), offer(), offer(), offer())
}

internal class RespawnLoadoutPacket(val view: LoadoutView, val balance: Int) : CustomPacketPayload {
    override fun type() = TYPE
    companion object {
        val TYPE = CustomPacketPayload.Type<RespawnLoadoutPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "respawn_loadout"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, RespawnLoadoutPacket> = StreamCodec.ofMember(::encode, ::decode)

        private fun encode(packet: RespawnLoadoutPacket, buf: RegistryFriendlyByteBuf) {
            buf.writeLoadouts(packet.view)
            buf.writeInt(packet.balance)
        }

        private fun decode(buf: RegistryFriendlyByteBuf) = RespawnLoadoutPacket(buf.readLoadouts(), buf.readInt())

        fun handle(packet: RespawnLoadoutPacket, ctx: IPayloadContext) {
            SvoShopClientEventHandler.onOffer(packet.view, packet.balance)
        }
    }
}

/** No price, product IDs, NBT or item quantities are ever read from the client. */
internal class LoadoutActionPacket(val token: UUID, val action: LoadoutAction) : CustomPacketPayload {
    override fun type() = TYPE
    companion object {
        val TYPE = CustomPacketPayload.Type<LoadoutActionPacket>(ResourceLocation.fromNamespaceAndPath(SvoShopMod.MODID, "loadout_action"))
        val CODEC: StreamCodec<RegistryFriendlyByteBuf, LoadoutActionPacket> = StreamCodec.ofMember(::encode, ::decode)

        private fun encode(packet: LoadoutActionPacket, buf: RegistryFriendlyByteBuf) {
            buf.writeUUID(packet.token)
            buf.writeEnum(packet.action)
        }

        private fun decode(buf: RegistryFriendlyByteBuf) = LoadoutActionPacket(buf.readUUID(), buf.readEnum(LoadoutAction::class.java))

        fun handle(packet: LoadoutActionPacket, ctx: IPayloadContext) {
            if (!SvoShopMod.serverEnabled) return
            val player = ctx.player() as? ServerPlayer ?: return
            LoadoutService.handle(player, packet.token, packet.action)
        }
    }
}
