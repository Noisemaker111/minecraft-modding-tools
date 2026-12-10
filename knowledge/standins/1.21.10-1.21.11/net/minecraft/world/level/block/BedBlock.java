package mmt.standin.net.minecraft.world.level.block;

import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;

/**
 * 1.21.10 BedBlock.canSetSpawn read DimensionType.bedWorks. 1.21.11 stores spawn and sleep rules in BED_RULE.
 * The legacy query has only a level, so use its dimension-level rule and the game's own spawn check.
 */
public final class BedBlock {

    private BedBlock() {}

    public static boolean canSetSpawn(Level level) {
        BedRule bedRule = (BedRule) level.environmentAttributes().getDimensionValue(EnvironmentAttributes.BED_RULE);
        return bedRule.canSetSpawn(level);
    }
}
