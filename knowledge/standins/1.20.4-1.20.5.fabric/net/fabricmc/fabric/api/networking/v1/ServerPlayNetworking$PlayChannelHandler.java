package mmt.standin.net.fabricmc.fabric.api.networking.v1;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.StreamDecoder;
import net.minecraft.network.codec.StreamEncoder;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/**
 * Fabric API 1.20.4's ServerPlayNetworking.PlayChannelHandler (fabric-networking-api-v1 0.97.3) on 1.20.5 (0.97.8), and
 * the channel payload every stand-in of the old byte-buffer API sends.
 *
 * Read from both releases: 0.97.3 let a mod register a handler for a channel id and send a FriendlyByteBuf it wrote
 * under that id; the receiver got the bytes as a FriendlyByteBuf, on the network thread. 0.97.8 removed every
 * byte-buffer method: a payload is a CustomPacketPayload whose type (CustomPacketPayload.Type, a channel id) is
 * registered with a StreamCodec in PayloadTypeRegistry.playC2S()/playS2C() before a receiver is registered
 * (GlobalReceiverRegistry.assertPayloadType), the vanilla custom payload packets look the codec up there by id when
 * they read and write (CustomPayloadC2SPacketMixin, CustomPayloadS2CPacketMixin), and a handler gets the decoded payload
 * and a Context on the game thread (ServerPlayNetworkAddon.receive: server.execute). The registry is a plain map with
 * no freeze, so a channel can be registered whenever a mod first names it.
 *
 * So Bytes is the old channel's payload: the bytes the mod wrote, under the mod's channel id, its codec the bytes as
 * they are, registered for both directions the first time an id is used, on both sides of the connection as the old
 * API used it. A handler gets a RegistryFriendlyByteBuf over those bytes (1.20.5's game reads items and components
 * from one) and runs on the game thread, where the old one ran on the network thread: a mod that handed its work to
 * server.execute(...) runs it at once, there, as before.
 *
 * Agrees with Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html): "In Fabric Networking API, the previous
 * PacketByteBuf-based APIs were removed; the newer, FabricPacket-based API was rewritten to make use of the vanilla
 * CustomPayload interface."
 */
public interface ServerPlayNetworking$PlayChannelHandler {

    void receive(MinecraftServer server, ServerPlayer player, ServerGamePacketListenerImpl handler, FriendlyByteBuf buf, PacketSender responseSender);

    /** The bytes a mod wrote on one channel, as 1.20.4's API sent them. */
    record Bytes(CustomPacketPayload.Type type, byte[] data) implements CustomPacketPayload {

        static final Map TYPES = new ConcurrentHashMap();

        public Bytes(ResourceLocation id, FriendlyByteBuf buf) {
            this(type(id), written(buf));
        }

        /** The channel's payload type, its codec registered for both directions on first use. */
        public static CustomPacketPayload.Type type(ResourceLocation id) {
            return (CustomPacketPayload.Type) TYPES.computeIfAbsent(id, k -> {
                CustomPacketPayload.Type type = new CustomPacketPayload.Type((ResourceLocation) k);
                StreamCodec codec = StreamCodec.of(
                    (StreamEncoder) (buf, payload) -> ((ByteBuf) buf).writeBytes(((Bytes) payload).data()),
                    (StreamDecoder) buf -> new Bytes(type, copy((ByteBuf) buf)));
                register(PayloadTypeRegistry.playC2S(), type, codec);
                register(PayloadTypeRegistry.playS2C(), type, codec);
                return type;
            });
        }

        private static void register(PayloadTypeRegistry registry, CustomPacketPayload.Type type, StreamCodec codec) {
            try {
                registry.register(type, codec);
            } catch (IllegalArgumentException alreadyRegistered) {
                // another copy of this class registered the channel first; its payloads are read below all the same
            }
        }

        /** What the mod wrote, its buffer left as it was (1.20.4's packet copied it when written). */
        private static byte[] written(ByteBuf buf) {
            byte[] data = new byte[buf.readableBytes()];
            buf.getBytes(buf.readerIndex(), data);
            return data;
        }

        private static byte[] copy(ByteBuf buf) {
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return data;
        }

        /** What a handler reads: the payload's bytes over the connection's registries. */
        public static FriendlyByteBuf buf(Object payload, RegistryAccess registries) {
            return new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(((Bytes) payload).data()), registries);
        }
    }

    /** A 1.20.4 handler as the payload handler 1.20.5 calls. */
    record Payloads(ServerPlayNetworking$PlayChannelHandler handler) implements net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.PlayPayloadHandler {

        public void receive(CustomPacketPayload payload, net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.Context context) {
            ServerPlayer player = context.player();
            handler.receive(player.getServer(), player, player.connection, Bytes.buf(payload, player.registryAccess()), context.responseSender());
        }

        public static ServerPlayNetworking$PlayChannelHandler old(Object removed) {
            return removed instanceof Payloads p ? p.handler() : null;
        }
    }
}
