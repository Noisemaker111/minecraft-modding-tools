package mmt.standin.net.minecraft.world.entity.vehicle;

/**
 * 1.21.1's AbstractMinecart.Type enum on 1.21.2.
 *
 * Read from both releases: 1.21.1 defined AbstractMinecart.Type with RIDEABLE, CHEST, FURNACE, TNT, SPAWNER, HOPPER,
 * COMMAND_BLOCK. 1.21.2 removed this enum in favor of EntityType checks.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): AbstractMinecart.Type was removed.
 */
public enum AbstractMinecart$Type {

    RIDEABLE,
    CHEST,
    FURNACE,
    TNT,
    SPAWNER,
    HOPPER,
    COMMAND_BLOCK
}
