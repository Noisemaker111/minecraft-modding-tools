package mmt.standin.net.fabricmc.fabric.api.object.builder.v1.block;

import java.util.function.Function;
import mmt.standin.net.minecraft.world.level.material.Material;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.material.MapColor;

/**
 * Fabric API 0.87.2's FabricBlockSettings.of(Material, ...) on 0.83.0 for Minecraft 1.20.
 * The old constructors passed the material and optional map color to vanilla. The new create() makes the
 * Fabric settings and vanilla's 1.20 properties carry the former material flags.
 */
public final class FabricBlockSettings {
    private FabricBlockSettings() {}

    public static net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings of(Material material) {
        return material.applyTo(net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings.create());
    }

    public static net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings of(Material material, MapColor color) {
        net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings settings = of(material);
        settings.mapColor(color);
        return settings;
    }

    public static net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings of(Material material, DyeColor color) {
        net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings settings = of(material);
        settings.mapColor(color);
        return settings;
    }

    public static net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings of(Material material, Function color) {
        net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings settings = of(material);
        settings.mapColor(color);
        return settings;
    }
}
