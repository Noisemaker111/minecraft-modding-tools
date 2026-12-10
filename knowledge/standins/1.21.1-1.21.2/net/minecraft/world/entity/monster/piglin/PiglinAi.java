package mmt.standin.net.minecraft.world.entity.monster.piglin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * 1.21.1's PiglinAi.angerNearbyPiglins(Player, boolean) on 1.21.2.
 *
 * Read from both releases: 1.21.1 took (Player, boolean) and operated on the player's level (server-side only).
 * 1.21.2 added a leading ServerLevel parameter: PiglinAi.angerNearbyPiglins(ServerLevel, Player, boolean).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): PiglinAi#angerNearbyPiglins now requires ServerLevel.
 */
public final class PiglinAi {

    private PiglinAi() {}

    public static void angerNearbyPiglins(Player player, boolean requireVisibility) {
        if (player.level() instanceof ServerLevel server) {
            net.minecraft.world.entity.monster.piglin.PiglinAi.angerNearbyPiglins(server, player, requireVisibility);
        }
    }
}
