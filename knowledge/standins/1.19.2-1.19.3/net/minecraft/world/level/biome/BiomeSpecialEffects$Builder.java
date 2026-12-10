package mmt.standin.net.minecraft.world.level.biome;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.biome.BiomeSpecialEffects.Builder;

/**
 * 1.19.2's ambientLoopSound stored the sound event in the builder. 1.19.3 stores a holder for that event.
 * Its registry can supply the reference for a registered sound and a direct holder for an inline sound.
 */
public final class BiomeSpecialEffects$Builder {

    private BiomeSpecialEffects$Builder() {}

    public static Builder ambientLoopSound(Builder self, SoundEvent sound) {
        return self.ambientLoopSound(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound));
    }
}
