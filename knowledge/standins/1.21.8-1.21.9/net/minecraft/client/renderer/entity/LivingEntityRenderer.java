package mmt.standin.net.minecraft.client.renderer.entity;

import net.minecraft.ChatFormatting;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;

/**
 * 1.21.8's static inversion test recognized the two inversion names on named mobs and players,
 * with cape visibility required for players. 1.21.9's renderer-specific methods use the same
 * name test for mobs and check cape visibility in AvatarRenderer. The legacy query still takes
 * only the entity and uses its name and player model parts.
 */
public final class LivingEntityRenderer {

    private LivingEntityRenderer() {}

    public static boolean isEntityUpsideDown(LivingEntity entity) {
        if (!(entity instanceof Player) && !entity.hasCustomName()) {
            return false;
        }
        String name = ChatFormatting.stripFormatting(entity.getName().getString());
        return ("Dinnerbone".equals(name) || "Grumm".equals(name))
            && (!(entity instanceof Player player) || player.isModelPartShown(PlayerModelPart.CAPE));
    }
}
