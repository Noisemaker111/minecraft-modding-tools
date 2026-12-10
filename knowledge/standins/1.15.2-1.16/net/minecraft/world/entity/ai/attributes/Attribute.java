package mmt.standin.net.minecraft.world.entity.ai.attributes;

import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.15.2 BaseAttribute.getName returns its registered name. 1.16 registers ResourceLocations instead.
 * Reverse the canonical names in 1.16 AttributesRename, then keep other attributes' registry IDs.
 */
public final class Attribute {

    private Attribute() {}

    public static String getName(net.minecraft.world.entity.ai.attributes.Attribute self) {
        ResourceLocation key = Registry.ATTRIBUTE.getKey(self);
        if (key == null) {
            return self.getDescriptionId();
        }
        if (!key.getNamespace().equals("minecraft")) {
            return key.toString();
        }
        switch (key.getPath()) {
            case "generic.max_health":
                return "generic.maxHealth";
            case "zombie.spawn_reinforcements":
                return "zombie.spawnReinforcements";
            case "horse.jump_strength":
                return "horse.jumpStrength";
            case "generic.follow_range":
                return "generic.followRange";
            case "generic.knockback_resistance":
                return "generic.knockbackResistance";
            case "generic.movement_speed":
                return "generic.movementSpeed";
            case "generic.flying_speed":
                return "generic.flyingSpeed";
            case "generic.attack_damage":
                return "generic.attackDamage";
            case "generic.attack_knockback":
                return "generic.attackKnockback";
            case "generic.attack_speed":
                return "generic.attackSpeed";
            case "generic.armor_toughness":
                return "generic.armorToughness";
            default:
                return key.getPath();
        }
    }
}
