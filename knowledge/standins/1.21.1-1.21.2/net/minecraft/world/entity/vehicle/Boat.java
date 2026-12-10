package mmt.standin.net.minecraft.world.entity.vehicle;

import java.util.function.Supplier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/**
 * 1.21.1's Boat(EntityType, Level) and Boat.getVariant() on 1.21.2.
 *
 * Read from both releases: 1.21.1's Boat took (EntityType, Level) and exposed getVariant() returning Boat.Type. 1.21.2
 * added a Supplier<Item> dropItem parameter to Boat's constructor and split boat variants into separate EntityTypes.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Boat now takes Supplier<Item> and Boat.Type was replaced by per-wood EntityTypes.
 */
public class Boat extends net.minecraft.world.entity.vehicle.Boat {

    public Boat(EntityType type, Level level) {
        super(type, level, () -> Items.OAK_BOAT);
    }

    public Boat(EntityType type, Level level, Supplier dropItem) {
        super(type, level, dropItem);
    }

    public static net.minecraft.world.entity.vehicle.Boat init(EntityType type, Level level) {
        return new Boat(type, level);
    }

    public static Boat$Type getVariant(net.minecraft.world.entity.vehicle.Boat self) {
        EntityType type = self.getType();
        if (type == EntityType.SPRUCE_BOAT || type == EntityType.SPRUCE_CHEST_BOAT) {
            return Boat$Type.SPRUCE;
        }
        if (type == EntityType.BIRCH_BOAT || type == EntityType.BIRCH_CHEST_BOAT) {
            return Boat$Type.BIRCH;
        }
        if (type == EntityType.JUNGLE_BOAT || type == EntityType.JUNGLE_CHEST_BOAT) {
            return Boat$Type.JUNGLE;
        }
        if (type == EntityType.ACACIA_BOAT || type == EntityType.ACACIA_CHEST_BOAT) {
            return Boat$Type.ACACIA;
        }
        if (type == EntityType.CHERRY_BOAT || type == EntityType.CHERRY_CHEST_BOAT) {
            return Boat$Type.CHERRY;
        }
        if (type == EntityType.DARK_OAK_BOAT || type == EntityType.DARK_OAK_CHEST_BOAT) {
            return Boat$Type.DARK_OAK;
        }
        if (type == EntityType.MANGROVE_BOAT || type == EntityType.MANGROVE_CHEST_BOAT) {
            return Boat$Type.MANGROVE;
        }
        if (type == EntityType.BAMBOO_RAFT || type == EntityType.BAMBOO_CHEST_RAFT) {
            return Boat$Type.BAMBOO;
        }
        return Boat$Type.OAK;
    }
}
