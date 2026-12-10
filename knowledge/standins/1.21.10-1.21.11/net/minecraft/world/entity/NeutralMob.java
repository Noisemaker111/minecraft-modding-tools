package mmt.standin.net.minecraft.world.entity;

/**
 * 1.21.10 stored remaining anger ticks. 1.21.11 stores an end tick and tests whether it is in the future in isAngry.
 * Read the countdown from that same clock, including the zero used for a mob whose anger has expired.
 */
public final class NeutralMob {

    private NeutralMob() {}

    public static int getRemainingPersistentAngerTime(net.minecraft.world.entity.NeutralMob self) {
        long endTime = self.getPersistentAngerEndTime();
        if (endTime <= 0L) {
            return 0;
        }
        return (int) Math.clamp(endTime - self.level().getGameTime(), 0L, Integer.MAX_VALUE);
    }
}
