package mmt.standin.net.fabricmc.fabric.api.item.v1;

import net.fabricmc.fabric.api.item.v1.CustomDamageHandler;
import net.fabricmc.fabric.api.item.v1.EquipmentSlotProvider;
import net.fabricmc.fabric.api.item.v1.FabricItem;
import net.minecraft.world.flag.FeatureFlag;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/**
 * Fabric API 1.20.4's FabricItemSettings (fabric-item-api-v1 0.97.3) on 1.20.5 (0.97.8), which drops the class.
 *
 * Read from both releases: 0.97.3's FabricItemSettings was an Item.Properties whose own methods each called the game's
 * (maxCount: stacksTo, maxDamage: durability, maxDamageIfAbsent: defaultDurability, recipeRemainder: craftRemainder,
 * fireproof: fireResistant, requires: requiredFeatures, food, rarity) and returned the settings, and whose
 * equipmentSlot and customDamage kept Fabric's extra item data. 0.97.8 removed the class: Item.Properties itself has
 * equipmentSlot and customDamage (FabricItem.Settings, an interface Fabric adds to it), and the game's 1.20.5 methods
 * are the ones 0.97.3 called, except defaultDurability, which set the durability only when none was set yet (the
 * Properties' maxDamage still 0). 1.20.5's Properties keep durability as a component no method reads back, so these
 * settings note when a durability was set through them; durability set any other way is not seen.
 *
 * Fabric's 1.20.5 post (https://fabricmc.net/2024/04/19/1205.html) does not name this class; it is from the two Fabric
 * API releases' code alone.
 */
public class FabricItemSettings extends Item.Properties {

    private boolean durable;

    public FabricItemSettings() {
    }

    public FabricItemSettings equipmentSlot(EquipmentSlotProvider equipmentSlotProvider) {
        ((FabricItem.Settings) (Object) this).equipmentSlot(equipmentSlotProvider);
        return this;
    }

    public FabricItemSettings customDamage(CustomDamageHandler handler) {
        ((FabricItem.Settings) (Object) this).customDamage(handler);
        return this;
    }

    @Override
    public FabricItemSettings food(FoodProperties foodComponent) {
        super.food(foodComponent);
        return this;
    }

    public FabricItemSettings maxCount(int maxCount) {
        super.stacksTo(maxCount);
        return this;
    }

    public FabricItemSettings maxDamageIfAbsent(int maxDamage) {
        return durable ? this : maxDamage(maxDamage);
    }

    public FabricItemSettings maxDamage(int maxDamage) {
        durability(maxDamage);
        return this;
    }

    @Override
    public Item.Properties durability(int maxDamage) {
        durable = maxDamage != 0;
        return super.durability(maxDamage);
    }

    public FabricItemSettings recipeRemainder(Item recipeRemainder) {
        super.craftRemainder(recipeRemainder);
        return this;
    }

    @Override
    public FabricItemSettings rarity(Rarity rarity) {
        super.rarity(rarity);
        return this;
    }

    public FabricItemSettings fireproof() {
        super.fireResistant();
        return this;
    }

    public FabricItemSettings requires(FeatureFlag... features) {
        super.requiredFeatures(features);
        return this;
    }
}
