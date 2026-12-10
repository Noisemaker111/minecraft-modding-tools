package mmt.standin.net.minecraft.world.level.block.entity;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.FuelValues;

/**
 * 1.21.1's AbstractFurnaceBlockEntity.isFuel(ItemStack) and getBurnDuration(ItemStack) on 1.21.2.
 *
 * Read from both releases: 1.21.1 kept a static burn-time map on AbstractFurnaceBlockEntity and exposed static
 * isFuel(ItemStack) and instance getBurnDuration(ItemStack). 1.21.2 moved burn times into FuelValues (accessible per
 * level via level.fuelValues(), or constructed via FuelValues.vanillaBurnTimes(registries, featureFlags)) and changed
 * getBurnDuration to take (FuelValues, ItemStack).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): furnace fuel methods moved to FuelValues.
 */
public final class AbstractFurnaceBlockEntity {

    private AbstractFurnaceBlockEntity() {}

    public static boolean isFuel(ItemStack stack) {
        return vanillaFuels().isFuel(stack);
    }

    public static int getBurnDuration(net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity self, ItemStack stack) {
        Level level = self.getLevel();
        FuelValues fuels = level != null ? level.fuelValues() : vanillaFuels();
        return fuels.burnDuration(stack);
    }

    private static FuelValues vanillaFuels() {
        return FuelValues.vanillaBurnTimes(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY), FeatureFlags.DEFAULT_FLAGS);
    }
}
