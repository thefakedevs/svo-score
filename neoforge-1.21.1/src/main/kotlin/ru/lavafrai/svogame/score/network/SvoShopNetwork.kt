package ru.lavafrai.svogame.score.network

import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent
import ru.lavafrai.svogame.score.network.packets.*

object SvoShopNetwork {
    fun register(event: RegisterPayloadHandlersEvent) {
        // NeoForge dispatches these payloads on the logical main thread by default.
        val registrar = event.registrar("7")
        registrar.playToServer(LoadoutActionPacket.TYPE, LoadoutActionPacket.CODEC, LoadoutActionPacket::handle)
        registrar.playToClient(RespawnLoadoutPacket.TYPE, RespawnLoadoutPacket.CODEC, RespawnLoadoutPacket::handle)
        registrar.playToServer(CasinoActionPacket.TYPE, CasinoActionPacket.CODEC, CasinoActionPacket::handle)
        registrar.playToClient(CasinoOpeningClearPacket.TYPE, CasinoOpeningClearPacket.CODEC, CasinoOpeningClearPacket::handle)
        registrar.playToClient(CasinoOpeningLookPacket.TYPE, CasinoOpeningLookPacket.CODEC, CasinoOpeningLookPacket::handle)
        registrar.playToClient(CasinoOpeningSnapshotPacket.TYPE, CasinoOpeningSnapshotPacket.CODEC, CasinoOpeningSnapshotPacket::handle)
        registrar.playToClient(CasinoSnapshotPacket.TYPE, CasinoSnapshotPacket.CODEC, CasinoSnapshotPacket::handle)
        registrar.playToClient(SvoBalanceHudVisibilityPacket.TYPE, SvoBalanceHudVisibilityPacket.CODEC, SvoBalanceHudVisibilityPacket::handle)
        registrar.playToClient(SvoBalancePacket.TYPE, SvoBalancePacket.CODEC, SvoBalancePacket::handle)
        registrar.playToServer(SvoShopActionPacket.TYPE, SvoShopActionPacket.CODEC, SvoShopActionPacket::handle)
        registrar.playToClient(SvoShopSnapshotPacket.TYPE, SvoShopSnapshotPacket.CODEC, SvoShopSnapshotPacket::handle)
        registrar.playToClient(SvoShopTransactionResultPacket.TYPE, SvoShopTransactionResultPacket.CODEC, SvoShopTransactionResultPacket::handle)
    }

    fun sendToPlayer(player: ServerPlayer, packet: CustomPacketPayload) {
        PacketDistributor.sendToPlayer(player, packet)
    }

    fun sendToServer(packet: CustomPacketPayload) {
        PacketDistributor.sendToServer(packet)
    }
}
