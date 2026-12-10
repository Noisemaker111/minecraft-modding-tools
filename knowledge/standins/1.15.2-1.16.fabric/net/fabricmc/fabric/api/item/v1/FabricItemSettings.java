package mmt.standin.net.fabricmc.fabric.api.item.v1;

import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/**
 * Fabric API 0.28.5+1.15's FabricItemSettings forwards the vanilla settings to Item.Properties and preserves the
 * fluent subtype. The 1.16 hop pins API 0.14.1+build.372, whose item API has no builder or equipment-slot callback.
 * Minecraft 1.16 Item.Properties still provides each vanilla setting below.
 */
public class FabricItemSettings extends Item.Properties {

    public FabricItemSettings() {}

    @Override
    public FabricItemSettings food(FoodProperties food) {
        super.food(food);
        return this;
    }

    public FabricItemSettings maxCount(int count) {
        super.stacksTo(count);
        return this;
    }

    public FabricItemSettings maxDamageIfAbsent(int damage) {
        super.defaultDurability(damage);
        return this;
    }

    public FabricItemSettings maxDamage(int damage) {
        super.durability(damage);
        return this;
    }

    public FabricItemSettings recipeRemainder(Item item) {
        super.craftRemainder(item);
        return this;
    }

    public FabricItemSettings group(CreativeModeTab tab) {
        super.tab(tab);
        return this;
    }

    @Override
    public FabricItemSettings rarity(Rarity rarity) {
        super.rarity(rarity);
        return this;
    }
}
