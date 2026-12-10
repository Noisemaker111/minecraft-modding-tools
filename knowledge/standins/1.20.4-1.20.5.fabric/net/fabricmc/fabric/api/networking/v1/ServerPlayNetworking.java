package mmt.standin.net.fabricmc.fabric.api.networking.v1;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * Fabric API 1.20.4's byte-buffer ServerPlayNetworking methods (fabric-networking-api-v1 0.97.3) on 1.20.5 (0.97.8).
 *
 * Read from both releases: 0.97.3's registerGlobalReceiver/registerReceiver(id, handler), unregisterGlobalReceiver/
 * unregisterReceiver(id) (returning the handler removed), send(player, id, buf) and createS2CPacket(id, buf) took a
 * channel id and the bytes. 0.97.8 keeps each under its name for a payload type and a payload
 * (registerGlobalReceiver(Type, PlayPayloadHandler), send(player, CustomPacketPayload),
 * createS2CPacket(CustomPacketPayload)), and unregister still takes the id. Each old method goes through the channel's
 * payload (ServerPlayNetworking$PlayChannelHandler.Bytes, which says how and where it differs).
 *
 * Agrees with Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html): "In Fabric Networking API, the previous
 * PacketByteBuf-based APIs were removed".
 */
public final class ServerPlayNetworking {

    private ServerPlayNetworking() {}

    public static boolean registerGlobalReceiver(ResourceLocation id, ServerPlayNetworking$PlayChannelHandler handler) {
        return net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerGlobalReceiver(ServerPlayNetworking$PlayChannelHandler.Bytes.type(id), new ServerPlayNetworking$PlayChannelHandler.Payloads(handler));
    }

    public static ServerPlayNetworking$PlayChannelHandler unregisterGlobalReceiver(ResourceLocation id) {
        return ServerPlayNetworking$PlayChannelHandler.Payloads.old(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.unregisterGlobalReceiver(id));
    }

    public static boolean registerReceiver(ServerGamePacketListenerImpl listener, ResourceLocation id, ServerPlayNetworking$PlayChannelHandler handler) {
        return net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.registerReceiver(listener, ServerPlayNetworking$PlayChannelHandler.Bytes.type(id), new ServerPlayNetworking$PlayChannelHandler.Payloads(handler));
    }

    public static ServerPlayNetworking$PlayChannelHandler unregisterReceiver(ServerGamePacketListenerImpl listener, ResourceLocation id) {
        return ServerPlayNetworking$PlayChannelHandler.Payloads.old(net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.unregisterReceiver(listener, id));
    }

    public static void send(ServerPlayer player, ResourceLocation id, FriendlyByteBuf buf) {
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new ServerPlayNetworking$PlayChannelHandler.Bytes(id, buf));
    }

    public static Packet createS2CPacket(ResourceLocation id, FriendlyByteBuf buf) {
        return net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.createS2CPacket(new ServerPlayNetworking$PlayChannelHandler.Bytes(id, buf));
    }
}
