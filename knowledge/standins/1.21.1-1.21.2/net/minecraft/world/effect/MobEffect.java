package mmt.standin.net.minecraft.world.effect;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * 1.21.1's MobEffect.applyInstantenousEffect(Entity, Entity, LivingEntity, int, double) on 1.21.2.
 *
 * Read from both releases: 1.21.2 added a leading ServerLevel parameter to MobEffect.applyInstantenousEffect.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): MobEffect#applyInstantenousEffect now takes ServerLevel.
 */
public final class MobEffect {

    private MobEffect() {}

    public static void applyInstantenousEffect(net.minecraft.world.effect.MobEffect self, Entity source, Entity indirectSource, LivingEntity target, int amplifier, double health) {
        if (target.level() instanceof ServerLevel server) {
            self.applyInstantenousEffect(server, source, indirectSource, target, amplifier, health);
        }
    }
}
