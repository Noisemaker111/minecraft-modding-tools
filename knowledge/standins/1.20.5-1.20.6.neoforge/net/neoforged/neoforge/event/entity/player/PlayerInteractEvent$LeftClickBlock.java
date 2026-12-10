package mmt.standin.net.neoforged.neoforge.event.entity.player;

import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck.Result;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;

/** Block and item decisions moved from Event.Result in NeoForge 20.5.21-beta to TriState in 20.6.144. */
public final class PlayerInteractEvent$LeftClickBlock {
    private PlayerInteractEvent$LeftClickBlock() {}

    public static Result getUseBlock(LeftClickBlock event) {
        return fromTriState(event.getUseBlock());
    }

    public static Result getUseItem(LeftClickBlock event) {
        return fromTriState(event.getUseItem());
    }

    public static void setUseBlock(LeftClickBlock event, Result result) {
        event.setUseBlock(toTriState(result));
    }

    public static void setUseItem(LeftClickBlock event, Result result) {
        event.setUseItem(toTriState(result));
    }

    static Result fromTriState(TriState state) {
        return switch (state) {
            case null -> null;
            case FALSE -> Result.FAIL;
            case DEFAULT -> Result.DEFAULT;
            case TRUE -> Result.SUCCEED;
        };
    }

    static TriState toTriState(Result result) {
        return switch (result) {
            case null -> null;
            case FAIL -> TriState.FALSE;
            case DEFAULT -> TriState.DEFAULT;
            case SUCCEED -> TriState.TRUE;
        };
    }
}
