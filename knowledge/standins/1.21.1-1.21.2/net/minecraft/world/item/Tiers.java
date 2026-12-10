package mmt.standin.net.minecraft.world.item;

import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * 1.21.1's Tiers enum on 1.21.2, delegating to 1.21.2's ToolMaterial constants.
 *
 * Read from both releases: 1.21.1 defined Tiers (WOOD, STONE, IRON, DIAMOND, GOLD, NETHERITE) implementing Tier.
 * 1.21.2 moved their exact stats into ToolMaterial.WOOD..NETHERITE.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Tiers was replaced by ToolMaterial.
 */
public enum Tiers implements Tier {

    WOOD(ToolMaterial.WOOD),
    STONE(ToolMaterial.STONE),
    IRON(ToolMaterial.IRON),
    DIAMOND(ToolMaterial.DIAMOND),
    GOLD(ToolMaterial.GOLD),
    NETHERITE(ToolMaterial.NETHERITE);

    private final ToolMaterial material;

    Tiers(ToolMaterial material) {
        this.material = material;
    }

    @Override
    public int getUses() {
        return this.material.durability();
    }

    @Override
    public float getSpeed() {
        return this.material.speed();
    }

    @Override
    public float getAttackDamageBonus() {
        return this.material.attackDamageBonus();
    }

    @Override
    public TagKey getIncorrectBlocksForDrops() {
        return this.material.incorrectBlocksForDrops();
    }

    @Override
    public int getEnchantmentValue() {
        return this.material.enchantmentValue();
    }

    @Override
    public Ingredient getRepairIngredient() {
        return mmt.standin.net.minecraft.world.item.crafting.Ingredient.of(this.material.repairItems());
    }
}
