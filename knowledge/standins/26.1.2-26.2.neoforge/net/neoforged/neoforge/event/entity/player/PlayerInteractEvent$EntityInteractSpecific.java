package mmt.standin.net.neoforged.neoforge.event.entity.player;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;

/**
 * NeoForge 26.1.2.130's EntityInteractSpecific on 26.2.0.95's merged EntityInteract.
 * The old event stored the hit relative to the target in localPos. The 26.2 client still subtracts the target's
 * position in MultiPlayerGameMode#interact before sending the hit and passing it to the player interaction.
 * The new CommonHooks#onInteractEntity posts the same hit as EntityInteract#getLocation and reads cancellation
 * from that event, so subscribers must receive the actual event on the bus.
 */
public final class PlayerInteractEvent$EntityInteractSpecific {

    private PlayerInteractEvent$EntityInteractSpecific() {}

    public static EntityInteract init(Player player, InteractionHand hand, Entity target, Vec3 localPos) {
        return new EntityInteract(player, hand, target, localPos);
    }

    public static Vec3 getLocalPos(EntityInteract self) {
        return self.getLocation();
    }
}
