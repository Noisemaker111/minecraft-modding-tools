package mmt.standin.net.minecraft.server.level;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** The respawn position stored directly in RespawnConfig in 1.21.8 moved into RespawnData in 1.21.9. */
public final class ServerPlayer$RespawnConfig {

    private ServerPlayer$RespawnConfig() {}

    public static BlockPos pos(ServerPlayer.RespawnConfig self) {
        return self.respawnData().pos();
    }
}
