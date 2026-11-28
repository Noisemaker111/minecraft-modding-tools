package mmt.standin.net.minecraft.client.resources.sounds;

import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/**
 * 1.19.3's SimpleSoundInstance.forUI(Holder, float) on 1.19.2.
 *
 * Read from both releases: 1.19.3's is forUI(holder.value(), pitch), and forUI(SoundEvent, float) is the same in both.
 */
public final class SimpleSoundInstance {

    private SimpleSoundInstance() {}

    public static net.minecraft.client.resources.sounds.SimpleSoundInstance forUI(Holder sound, float pitch) {
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI((SoundEvent) sound.value(), pitch);
    }
}
