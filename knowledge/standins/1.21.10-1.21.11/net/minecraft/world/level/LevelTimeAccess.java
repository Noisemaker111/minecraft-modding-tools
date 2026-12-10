package mmt.standin.net.minecraft.world.level;

import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.MoonPhase;

/**
 * 1.21.10's LevelTimeAccess read the integer phase from DimensionType and used MOON_BRIGHTNESS_PER_PHASE. 1.21.11
 * exposes the indexed phase through the level's environment attributes. The vanilla brightness curve stays the same.
 *
 * NeoForge's 1.21.11 primer says "moonPhase replaced by EnvironmentAttributes#MOON_PHASE":
 * https://github.com/neoforged/.github/blob/main/primers/1.21.11/index.md
 */
public final class LevelTimeAccess {

    private static final float[] BRIGHTNESS = {1.0F, 0.75F, 0.5F, 0.25F, 0.0F, 0.25F, 0.5F, 0.75F};

    private LevelTimeAccess() {}

    public static int getMoonPhase(LevelReader self) {
        MoonPhase phase = (MoonPhase) self.environmentAttributes().getDimensionValue(EnvironmentAttributes.MOON_PHASE);
        return phase.index();
    }

    public static float getMoonBrightness(LevelReader self) {
        return BRIGHTNESS[getMoonPhase(self)];
    }
}
