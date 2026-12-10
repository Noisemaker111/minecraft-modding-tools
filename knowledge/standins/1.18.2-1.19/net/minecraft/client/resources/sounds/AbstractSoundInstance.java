package mmt.standin.net.minecraft.client.resources.sounds;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * 1.18.2's AbstractSoundInstance constructors on 1.19.
 *
 * 1.18.2 had no random source parameter and weighted sounds drew from their own random generator. In 1.19, each sound
 * instance carries the generator for sound resolution; 1.19 uses SoundInstance.createUnseededRandom() for unseeded sounds.
 */
public abstract class AbstractSoundInstance extends net.minecraft.client.resources.sounds.AbstractSoundInstance {

    protected AbstractSoundInstance(SoundEvent event, SoundSource source) {
        super(event, source, SoundInstance.createUnseededRandom());
    }

    protected AbstractSoundInstance(ResourceLocation location, SoundSource source) {
        super(location, source, SoundInstance.createUnseededRandom());
    }

    protected AbstractSoundInstance(SoundEvent event, SoundSource source, RandomSource random) {
        super(event, source, random);
    }

    protected AbstractSoundInstance(ResourceLocation location, SoundSource source, RandomSource random) {
        super(location, source, random);
    }
}
