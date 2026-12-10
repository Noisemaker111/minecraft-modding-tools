package mmt.standin.net.minecraft.server;

import mmt.standin.net.minecraft.server.players.GameProfileCache;

/** In 1.21.9 the server's Services exposes a ProfileResolver in place of the profile cache. */
public final class MinecraftServer {

    private MinecraftServer() {}

    public static GameProfileCache getProfileCache(net.minecraft.server.MinecraftServer self) {
        return new GameProfileCache(self.services().profileResolver());
    }
}
