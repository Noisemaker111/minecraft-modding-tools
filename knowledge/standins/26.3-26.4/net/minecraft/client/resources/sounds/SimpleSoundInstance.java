package mmt.standin.net.minecraft.client.resources.sounds;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/**
 * 26.3's SimpleSoundInstance.forUI for a SoundEvent on 26.4.
 *
 * Read from both releases: 26.3's forUI(SoundEvent, pitch) is forUI(sound, pitch, 0.25F), and its forUI(Holder, pitch) is
 * that with the holder's value. 26.4 has only forUI(Holder) and forUI(Holder, pitch, volume).
 */
public final class SimpleSoundInstance {

    private SimpleSoundInstance() {}

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(SoundEvent sound, float pitch) {
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(Holder.direct(sound), pitch, 0.25F);
    }

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(SoundEvent sound, float pitch, float volume) {
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(Holder.direct(sound), pitch, volume);
    }

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(Holder sound, float pitch) {
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, pitch, 0.25F);
    }
}
