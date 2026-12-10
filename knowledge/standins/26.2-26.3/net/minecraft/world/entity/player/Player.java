package mmt.standin.net.minecraft.world.entity.player;

import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * 26.2's Player.drop(stack, includeThrower) called drop with randomThrow false and swung on the client.
 * 26.3's drop takes includeThrower and a Prediction, and always uses randomThrow false. The 26.3 server
 * also passes PREDICTED for drops the client already handled. The NeoForge 26.3 primer lists the old overload's removal.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class Player {

    private Player() {}

    public static ItemEntity drop(net.minecraft.world.entity.player.Player self, ItemStack stack, boolean includeThrower) {
        return self.drop(stack, includeThrower, Prediction.PREDICTED);
    }
}
