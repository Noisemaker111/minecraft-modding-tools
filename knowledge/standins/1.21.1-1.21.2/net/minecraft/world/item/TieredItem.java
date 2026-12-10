package mmt.standin.net.minecraft.world.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.21.1's TieredItem on 1.21.2.
 *
 * Read from both releases: 1.21.1's TieredItem extended Item, configured durability from tier.getUses(), exposed
 * getTier(), getEnchantmentValue(), and isValidRepairItem(toRepair, repair). 1.21.2 folded TieredItem into Item via
 * ToolMaterial.applyCommonProperties.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): TieredItem was removed in favor of ToolMaterial properties on Item.
 */
public class TieredItem extends Item {

    private final Tier tier;

    public TieredItem(Tier tier, Item.Properties properties) {
        super(properties.durability(tier.getUses()).enchantable(tier.getEnchantmentValue()));
        this.tier = tier;
    }

    public Tier getTier() {
        return this.tier;
    }

    public int getEnchantmentValue() {
        return this.tier.getEnchantmentValue();
    }

    public boolean isValidRepairItem(ItemStack toRepair, ItemStack repair) {
        return this.tier.getRepairIngredient().test(repair);
    }
}
