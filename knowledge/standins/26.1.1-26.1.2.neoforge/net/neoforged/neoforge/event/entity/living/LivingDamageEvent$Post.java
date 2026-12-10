package mmt.standin.net.neoforged.neoforge.event.entity.living;

/**
 * NeoForge 26.1.1.15-beta's post-damage getter on 26.1.2.126. Both loader jars initialize
 * the old newDamage field and the new healthDamage field from DamageContainer.getNewDamage().
 * The new inflictedDamage field records an earlier value in the damage calculation.
 */
public final class LivingDamageEvent$Post {
    private LivingDamageEvent$Post() {}

    public static float getNewDamage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        return event.getHealthDamage();
    }
}
