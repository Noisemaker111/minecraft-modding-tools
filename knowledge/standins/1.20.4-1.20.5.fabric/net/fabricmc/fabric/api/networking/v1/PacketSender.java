package mmt.standin.net.fabricmc.fabric.api.networking.v1;

import net.fabricmc.fabric.api.networking.v1.LoginPacketSender;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;

/**
 * Fabric API 1.20.4's byte-buffer PacketSender methods (fabric-networking-api-v1 0.97.3) on 1.20.5 (0.97.8).
 *
 * Read from both releases: 0.97.3's createPacket(id, buf) made the side's custom payload packet from a channel id and
 * bytes, and sendPacket(id, buf[, listener]) sent it. 0.97.8 keeps createPacket(CustomPacketPayload) and
 * sendPacket(CustomPacketPayload[, listener]), made for whichever side the sender is. Each goes through the channel's
 * payload (ServerPlayNetworking$PlayChannelHandler.Bytes), registered for both directions, so one sender serves both.
 * Login is still byte-buffer based. QueryStart passes a LoginPacketSender, the subtype whose methods send login
 * queries directly. Keep those methods on the login path, including the original packet listener.
 *
 * Agrees with Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html): "In Fabric Networking API, the previous
 * PacketByteBuf-based APIs were removed".
 */
public final class PacketSender {

    private PacketSender() {}

    public static net.fabricmc.fabric.api.networking.v1.PacketSender from(LoginPacketSender sender) {
        return sender;
    }

    public static Packet createPacket(net.fabricmc.fabric.api.networking.v1.PacketSender self, ResourceLocation id, FriendlyByteBuf buf) {
        if (self instanceof LoginPacketSender login) {
            return login.createPacket(id, buf);
        }
        return self.createPacket(new ServerPlayNetworking$PlayChannelHandler.Bytes(id, buf));
    }

    public static void sendPacket(net.fabricmc.fabric.api.networking.v1.PacketSender self, ResourceLocation id, FriendlyByteBuf buf) {
        self.sendPacket(createPacket(self, id, buf));
    }

    public static void sendPacket(net.fabricmc.fabric.api.networking.v1.PacketSender self, ResourceLocation id, FriendlyByteBuf buf, PacketSendListener listener) {
        self.sendPacket(createPacket(self, id, buf), listener);
    }
}
