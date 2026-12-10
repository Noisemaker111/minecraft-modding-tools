package mmt.standin.net.minecraft.world.entity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;

/**
 * 1.21.1's LivingEntity.isInvulnerableTo(DamageSource) on 1.21.2.
 *
 * Read from both releases: 1.21.2 added a leading ServerLevel parameter to LivingEntity.isInvulnerableTo.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Entity/LivingEntity#isInvulnerableTo now takes ServerLevel.
 */
public final class LivingEntity {

    private LivingEntity() {}

    public static boolean isInvulnerableTo(net.minecraft.world.entity.LivingEntity self, DamageSource source) {
        return self.level() instanceof ServerLevel server && self.isInvulnerableTo(server, source);
    }
}
