package mmt.standin.net.minecraft.world.level.block.state;

import java.util.function.Function;
import mmt.standin.net.minecraft.world.level.material.Material;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;

/**
 * The four 1.19.4 Properties.of(Material, ...) factories, read from BlockBehaviour.Properties.
 * In 1.20 Properties.of() and mapColor(...) build the same settings without taking a material object.
 */
public final class BlockBehaviour$Properties {
    private BlockBehaviour$Properties() {}

    public static Properties of(Material material) {
        return material.applyTo(Properties.of());
    }

    public static Properties of(Material material, MapColor color) {
        return of(material).mapColor(color);
    }

    public static Properties of(Material material, DyeColor color) {
        return of(material).mapColor(color);
    }

    public static Properties of(Material material, Function color) {
        return of(material).mapColor(color);
    }
}
