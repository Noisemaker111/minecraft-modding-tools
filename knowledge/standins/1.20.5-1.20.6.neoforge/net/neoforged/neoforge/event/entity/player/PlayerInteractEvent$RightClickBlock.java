package mmt.standin.net.neoforged.neoforge.event.entity.player;

import static mmt.standin.net.neoforged.neoforge.event.entity.player.PlayerInteractEvent$LeftClickBlock.fromTriState;
import static mmt.standin.net.neoforged.neoforge.event.entity.player.PlayerInteractEvent$LeftClickBlock.toTriState;

import net.neoforged.neoforge.event.entity.living.MobSpawnEvent.PositionCheck.Result;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

/** Block and item decisions moved from Event.Result in NeoForge 20.5.21-beta to TriState in 20.6.144. */
public final class PlayerInteractEvent$RightClickBlock {
    private PlayerInteractEvent$RightClickBlock() {}

    public static Result getUseBlock(RightClickBlock event) {
        return fromTriState(event.getUseBlock());
    }

    public static Result getUseItem(RightClickBlock event) {
        return fromTriState(event.getUseItem());
    }

    public static void setUseBlock(RightClickBlock event, Result result) {
        event.setUseBlock(toTriState(result));
    }

    public static void setUseItem(RightClickBlock event, Result result) {
        event.setUseItem(toTriState(result));
    }
}
