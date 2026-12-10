package mmt.standin.net.minecraft.world.entity.monster;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * 1.21.1's Monster.isPreventingPlayerRest(Player) on 1.21.2.
 *
 * Read from both releases: 1.21.1's Monster.isPreventingPlayerRest(Player) took only the player. 1.21.2 added a
 * leading ServerLevel parameter: isPreventingPlayerRest(ServerLevel, Player).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Monster#isPreventingPlayerRest now takes ServerLevel.
 */
public final class Monster {

    private Monster() {}

    public static boolean isPreventingPlayerRest(net.minecraft.world.entity.monster.Monster self, Player player) {
        return self.level() instanceof ServerLevel server && self.isPreventingPlayerRest(server, player);
    }
}
