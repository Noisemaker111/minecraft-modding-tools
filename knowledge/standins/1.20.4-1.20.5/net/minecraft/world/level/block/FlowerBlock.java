package mmt.standin.net.minecraft.world.level.block;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 1.20.4's FlowerBlock(effect, duration, properties) on 1.20.5.
 *
 * Read from both releases: 1.20.4's constructor made the flower's suspicious stew effect from the MobEffect and a
 * duration in seconds, as ticks (seconds * 20), except for an instantaneous effect, whose duration it kept as given
 * (makeEffectList). 1.20.5's takes the effect's Holder and the seconds as a float and always makes floor(seconds * 20)
 * ticks. So the holder is the registry's own reference for the effect (BuiltInRegistries.MOB_EFFECT.wrapAsHolder), and
 * an instantaneous effect's duration is handed over as duration / 20 seconds, which comes back as the same ticks.
 * Written as the old class on the new one, so a mod's own subclass of FlowerBlock makes its block through the old
 * constructor too.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`net.minecraft.world.level.block.FlowerBlock` now takes in a `SuspiciousStewEffects`", of
 * which the (Holder, float) constructor makes its one entry.
 */
public class FlowerBlock extends net.minecraft.world.level.block.FlowerBlock {

    public FlowerBlock(MobEffect effect, int duration, BlockBehaviour.Properties properties) {
        super(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effect), effect.isInstantenous() ? duration / 20.0F : duration, properties);
    }

    public static net.minecraft.world.level.block.FlowerBlock init(MobEffect effect, int duration, BlockBehaviour.Properties properties) {
        return new FlowerBlock(effect, duration, properties);
    }
}
