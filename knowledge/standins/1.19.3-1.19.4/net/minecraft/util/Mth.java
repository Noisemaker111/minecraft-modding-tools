package mmt.standin.net.minecraft.util;

/**
 * 1.19.3's Mth.absFloor(double), Mth.fastFloor(double) and Mth.clamp(long, long, long) on 1.19.4.
 *
 * Read from both releases: 1.19.3's absFloor(x) was (int) x for x >= 0, else (int) (-x + 1.0); clamp(value, min, max) of
 * longs returned min below it, max above it, else the value. fastFloor used a cast after adding 1024, then subtracted
 * 1024 again. 1.19.4 dropped these overloads. These are 1.19.3's bodies.
 *
 * Fabric's 1.19.4 post (https://fabricmc.net/2023/03/01/1194.html) does not mention Mth, and NeoForge's primers begin at 1.20.2 -> 1.20.3; this is from the game's code alone.
 */
public final class Mth {

    private Mth() {}

    public static int absFloor(double x) {
        return (int) (x >= 0.0 ? x : -x + 1.0);
    }

    public static int fastFloor(double x) {
        return (int) (x + 1024.0) - 1024;
    }

    public static long clamp(long value, long min, long max) {
        if (value < min) {
            return min;
        }
        return value > max ? max : value;
    }
}
