package mmt.standin.net.minecraft.world.item;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;

/**
 * 1.21.1's MilkBucketItem on 1.21.2.
 *
 * Read from both releases: 1.21.1 had MilkBucketItem extending Item for Items.MILK_BUCKET (drinking clears all status
 * effects and converts to Items.BUCKET). 1.21.2 deleted MilkBucketItem and replaced Items.MILK_BUCKET with a plain Item
 * configured with DataComponents.CONSUMABLE (Consumables.MILK_BUCKET) and usingConvertsTo(Items.BUCKET).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): MilkBucketItem was removed in favor of the CONSUMABLE data component.
 */
public class MilkBucketItem extends Item {

    public MilkBucketItem(Item.Properties properties) {
        super(properties.component(DataComponents.CONSUMABLE, Consumables.MILK_BUCKET).usingConvertsTo(Items.BUCKET));
    }

    public static boolean isInstance(Object value) {
        return value instanceof MilkBucketItem || value == Items.MILK_BUCKET;
    }
}
