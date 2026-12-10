package mmt.standin.net.neoforged.bus.api;

import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck.Result;

/**
 * The porter routes bus 7.2.0's Event.Result to PositionCheck.Result in NeoForge 20.6.144.
 * Map the old constant names to the decisions in that enum.
 */
public final class Event$Result {
    private Event$Result() {}

    public static Result DENY() {
        return Result.FAIL;
    }

    public static Result ALLOW() {
        return Result.SUCCEED;
    }
}
