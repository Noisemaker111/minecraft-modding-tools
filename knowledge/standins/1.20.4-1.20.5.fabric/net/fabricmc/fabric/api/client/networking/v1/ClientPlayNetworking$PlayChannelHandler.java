package mmt.standin.net.fabricmc.fabric.api.client.networking.v1;

import mmt.standin.net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking$PlayChannelHandler;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Fabric API 1.20.4's ClientPlayNetworking.PlayChannelHandler (fabric-networking-api-v1 0.97.3) on 1.20.5 (0.97.8).
 *
 * Read from both releases: 0.97.3's handler got the client, its connection, the channel's bytes and a sender, on the
 * network thread. 0.97.8 removed it for PlayPayloadHandler(payload, Context), called on the client thread
 * (ClientPlayNetworkAddon.receive: client.execute); Context gives the client and the sender, and the client its
 * connection. The payload is the channel's bytes (ServerPlayNetworking$PlayChannelHandler.Bytes, which says how and
 * where it differs); the handler reads them over the connection's registries.
 *
 * Agrees with Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html): "In Fabric Networking API, the previous
 * PacketByteBuf-based APIs were removed".
 */
public interface ClientPlayNetworking$PlayChannelHandler {

    void receive(Minecraft client, ClientPacketListener handler, FriendlyByteBuf buf, PacketSender responseSender);

    /** A 1.20.4 handler as the payload handler 1.20.5 calls. */
    record Payloads(ClientPlayNetworking$PlayChannelHandler handler) implements net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.PlayPayloadHandler {

        public void receive(CustomPacketPayload payload, net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.Context context) {
            ClientPacketListener connection = context.client().getConnection();
            handler.receive(context.client(), connection, ServerPlayNetworking$PlayChannelHandler.Bytes.buf(payload, connection.registryAccess()), context.responseSender());
        }

        public static ClientPlayNetworking$PlayChannelHandler old(Object removed) {
            return removed instanceof Payloads p ? p.handler() : null;
        }
    }
}
