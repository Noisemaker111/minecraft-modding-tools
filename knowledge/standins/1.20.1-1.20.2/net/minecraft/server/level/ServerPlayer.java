package mmt.standin.net.minecraft.server.level;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;

/**
 * 1.20.1 constructed a player before receiving client settings in play. 1.20.2 usually gets
 * ClientInformation during the configuration phase described in Fabric's 1.20.2 update notes.
 * CommonListenerCookie.createInitial uses ClientInformation.createDefault before any client
 * settings have arrived, so use the same defaults for the old constructor.
 */
public final class ServerPlayer {

    private ServerPlayer() {}

    public static net.minecraft.server.level.ServerPlayer init(MinecraftServer server, ServerLevel level, GameProfile profile) {
        return new net.minecraft.server.level.ServerPlayer(server, level, profile, ClientInformation.createDefault());
    }
}
