package mmt.standin.net.minecraft.world.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;

/**
 * 1.20.4's Item.getFoodProperties() and isEdible() on 1.20.5.
 *
 * Read from both releases: 1.20.4's Item kept the FoodProperties its Properties were given (null for an item that is no
 * food); getFoodProperties() gave them and isEdible() said whether there were any. 1.20.5 moved them into the item's
 * default components: Item.Properties.food(...) sets DataComponents.FOOD, read from components(). The same value, read
 * from where the item keeps it now. (A stack whose own components change its food is a 1.20.5 thing no 1.20.4 mod asks
 * about.)
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0), which lists `getFoodProperties` and `isEdible` among Item's methods moved to data components.
 */
public final class Item {

    private Item() {}

    public static FoodProperties getFoodProperties(net.minecraft.world.item.Item self) {
        return (FoodProperties) self.components().get(DataComponents.FOOD);
    }

    public static boolean isEdible(net.minecraft.world.item.Item self) {
        return self.components().has(DataComponents.FOOD);
    }
}
