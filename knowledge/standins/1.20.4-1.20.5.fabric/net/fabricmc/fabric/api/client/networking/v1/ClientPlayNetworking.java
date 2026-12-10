package mmt.standin.net.fabricmc.fabric.api.client.networking.v1;

import mmt.standin.net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking$PlayChannelHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;

/**
 * Fabric API 1.20.4's byte-buffer ClientPlayNetworking methods (fabric-networking-api-v1 0.97.3) on 1.20.5 (0.97.8).
 *
 * Read from both releases: 0.97.3's registerGlobalReceiver/registerReceiver(id, handler), unregisterGlobalReceiver/
 * unregisterReceiver(id) (returning the handler removed), send(id, buf) and createC2SPacket(id, buf) took a channel id
 * and the bytes. 0.97.8 keeps each under its name for a payload type and a payload (registerGlobalReceiver(Type,
 * PlayPayloadHandler), send(CustomPacketPayload), createC2SPacket(CustomPacketPayload)), and unregister still takes the
 * id. Each old method goes through the channel's payload (ServerPlayNetworking$PlayChannelHandler.Bytes, which says how
 * and where it differs).
 *
 * Agrees with Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html): "In Fabric Networking API, the previous
 * PacketByteBuf-based APIs were removed".
 */
public final class ClientPlayNetworking {

    private ClientPlayNetworking() {}

    public static boolean registerGlobalReceiver(ResourceLocation id, ClientPlayNetworking$PlayChannelHandler handler) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(ServerPlayNetworking$PlayChannelHandler.Bytes.type(id), new ClientPlayNetworking$PlayChannelHandler.Payloads(handler));
    }

    public static ClientPlayNetworking$PlayChannelHandler unregisterGlobalReceiver(ResourceLocation id) {
        return ClientPlayNetworking$PlayChannelHandler.Payloads.old(net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.unregisterGlobalReceiver(id));
    }

    public static boolean registerReceiver(ResourceLocation id, ClientPlayNetworking$PlayChannelHandler handler) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerReceiver(ServerPlayNetworking$PlayChannelHandler.Bytes.type(id), new ClientPlayNetworking$PlayChannelHandler.Payloads(handler));
    }

    public static ClientPlayNetworking$PlayChannelHandler unregisterReceiver(ResourceLocation id) {
        return ClientPlayNetworking$PlayChannelHandler.Payloads.old(net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.unregisterReceiver(id));
    }

    public static void send(ResourceLocation id, FriendlyByteBuf buf) {
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new ServerPlayNetworking$PlayChannelHandler.Bytes(id, buf));
    }

    public static Packet createC2SPacket(ResourceLocation id, FriendlyByteBuf buf) {
        return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.createC2SPacket(new ServerPlayNetworking$PlayChannelHandler.Bytes(id, buf));
    }
}
