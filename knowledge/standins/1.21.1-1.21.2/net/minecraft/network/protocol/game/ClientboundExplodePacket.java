package mmt.standin.net.minecraft.network.protocol.game;

import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;

/**
 * 1.21.1's ClientboundExplodePacket constructor and coordinate accessors on 1.21.2.
 *
 * Read from both releases: 1.21.1 sent x, y, z, power, toBlow, knockback, blockInteraction, smallParticle,
 * largeParticle, sound and exposed getX/getY/getZ(). 1.21.2 turned ClientboundExplodePacket into a record holding
 * (Vec3 center, Optional<Vec3> playerKnockback, ParticleOptions explosionParticle, Holder<SoundEvent> explosionSound).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ClientboundExplodePacket was simplified to a record with center().
 */
public final class ClientboundExplodePacket {

    private ClientboundExplodePacket() {}

    public static net.minecraft.network.protocol.game.ClientboundExplodePacket init(double x, double y, double z, float power, List toBlow, Vec3 knockback, Explosion.BlockInteraction blockInteraction, ParticleOptions smallParticle, ParticleOptions largeParticle, Holder sound) {
        return new net.minecraft.network.protocol.game.ClientboundExplodePacket(new Vec3(x, y, z), Optional.ofNullable(knockback), power >= 2.0F ? largeParticle : smallParticle, sound);
    }

    public static double getX(net.minecraft.network.protocol.game.ClientboundExplodePacket self) {
        return self.center().x;
    }

    public static double getY(net.minecraft.network.protocol.game.ClientboundExplodePacket self) {
        return self.center().y;
    }

    public static double getZ(net.minecraft.network.protocol.game.ClientboundExplodePacket self) {
        return self.center().z;
    }
}
