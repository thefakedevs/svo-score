@file:Suppress("INFERRED_INVISIBLE_RETURN_TYPE_WARNING")

package ru.lavafrai.svogame.score.network

import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.NetworkRegistry
import net.minecraftforge.network.PacketDistributor
import net.minecraftforge.network.simple.SimpleChannel
import ru.lavafrai.svogame.score.SvoShopMod
import ru.lavafrai.svogame.score.network.packets.CasinoActionPacket
import ru.lavafrai.svogame.score.network.packets.CasinoOpeningClearPacket
import ru.lavafrai.svogame.score.network.packets.CasinoOpeningLookPacket
import ru.lavafrai.svogame.score.network.packets.CasinoOpeningSnapshotPacket
import ru.lavafrai.svogame.score.network.packets.CasinoSnapshotPacket
import ru.lavafrai.svogame.score.network.packets.SvoBalancePacket
import ru.lavafrai.svogame.score.network.packets.SvoBalanceHudVisibilityPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopActionPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopSnapshotPacket
import ru.lavafrai.svogame.score.network.packets.SvoShopTransactionResultPacket

object SvoShopNetwork {
    private const val PROTOCOL_VERSION = "4"

    val CHANNEL: SimpleChannel = NetworkRegistry.newSimpleChannel(
        ResourceLocation(SvoShopMod.MODID, "main"),
        { PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION },
        { it == PROTOCOL_VERSION },
    )

    private var packetId = 0
    private fun nextId(): Int = packetId++

    fun register() {
        CHANNEL.registerMessage(
            nextId(),
            SvoShopActionPacket::class.java,
            SvoShopActionPacket::encode,
            SvoShopActionPacket::decode,
            SvoShopActionPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            SvoShopSnapshotPacket::class.java,
            SvoShopSnapshotPacket::encode,
            SvoShopSnapshotPacket::decode,
            SvoShopSnapshotPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            SvoBalancePacket::class.java,
            SvoBalancePacket::encode,
            SvoBalancePacket::decode,
            SvoBalancePacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            SvoBalanceHudVisibilityPacket::class.java,
            SvoBalanceHudVisibilityPacket::encode,
            SvoBalanceHudVisibilityPacket::decode,
            SvoBalanceHudVisibilityPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            CasinoActionPacket::class.java,
            CasinoActionPacket::encode,
            CasinoActionPacket::decode,
            CasinoActionPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            CasinoSnapshotPacket::class.java,
            CasinoSnapshotPacket::encode,
            CasinoSnapshotPacket::decode,
            CasinoSnapshotPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            SvoShopTransactionResultPacket::class.java,
            SvoShopTransactionResultPacket::encode,
            SvoShopTransactionResultPacket::decode,
            SvoShopTransactionResultPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            CasinoOpeningSnapshotPacket::class.java,
            CasinoOpeningSnapshotPacket::encode,
            CasinoOpeningSnapshotPacket::decode,
            CasinoOpeningSnapshotPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            CasinoOpeningClearPacket::class.java,
            CasinoOpeningClearPacket::encode,
            CasinoOpeningClearPacket::decode,
            CasinoOpeningClearPacket::handle,
        )
        CHANNEL.registerMessage(
            nextId(),
            CasinoOpeningLookPacket::class.java,
            CasinoOpeningLookPacket::encode,
            CasinoOpeningLookPacket::decode,
            CasinoOpeningLookPacket::handle,
        )
    }

    fun sendToPlayer(player: ServerPlayer, packet: Any) {
        CHANNEL.send(PacketDistributor.PLAYER.with { player }, packet)
    }
}
