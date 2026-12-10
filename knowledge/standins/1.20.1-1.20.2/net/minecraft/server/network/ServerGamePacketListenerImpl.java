package mmt.standin.net.minecraft.server.network;

import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/**
 * 1.20.1's play listener started with the supplied player and connection and no measured latency.
 * In 1.20.2 the listener receives the profile, latency, and client settings via CommonListenerCookie
 * from the configuration phase described in Fabric's 1.20.2 update notes. Use the supplied player's
 * profile and current settings for that cookie, with the same initial latency of zero.
 */
public final class ServerGamePacketListenerImpl {

    private ServerGamePacketListenerImpl() {}

    public static net.minecraft.server.network.ServerGamePacketListenerImpl init(MinecraftServer server, Connection connection, ServerPlayer player) {
        CommonListenerCookie cookie = new CommonListenerCookie(player.getGameProfile(), 0, player.clientInformation());
        return new net.minecraft.server.network.ServerGamePacketListenerImpl(server, connection, player, cookie);
    }
}
