package mmt.standin.net.minecraft.world.item;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.crafting.Ingredient;

/**
 * 1.21.1's Tier interface on 1.21.2.
 *
 * Read from both releases: 1.21.1 defined Tier with getUses(), getSpeed(), getAttackDamageBonus(),
 * getIncorrectBlocksForDrops(), getEnchantmentValue(), getRepairIngredient(), and default createToolProperties(TagKey).
 * 1.21.2 replaced Tier and Tiers with the ToolMaterial record.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Tier and Tiers were replaced by ToolMaterial.
 */
public interface Tier {

    int getUses();

    float getSpeed();

    float getAttackDamageBonus();

    TagKey getIncorrectBlocksForDrops();

    int getEnchantmentValue();

    Ingredient getRepairIngredient();

    default Tool createToolProperties(TagKey blocks) {
        return new Tool(
            List.of(
                Tool.Rule.deniesDrops(BuiltInRegistries.BLOCK.getOrThrow(this.getIncorrectBlocksForDrops())),
                Tool.Rule.minesAndDrops(BuiltInRegistries.BLOCK.getOrThrow(blocks), this.getSpeed())
            ),
            1.0F,
            1
        );
    }
}
