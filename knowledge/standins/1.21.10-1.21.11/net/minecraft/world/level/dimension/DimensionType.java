package mmt.standin.net.minecraft.world.level.dimension;

import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributes;

/**
 * 1.21.10's dimension-wide ultraWarm flag included whether water evaporates. 1.21.11 expresses that property through
 * WATER_EVAPORATES on the dimension's attributes. This restores the water rule for the legacy dimension query.
 */
public final class DimensionType {

    private DimensionType() {}

    public static boolean ultraWarm(net.minecraft.world.level.dimension.DimensionType self) {
        EnvironmentAttribute evaporates = EnvironmentAttributes.WATER_EVAPORATES;
        return (Boolean) self.attributes().applyModifier(evaporates, evaporates.defaultValue());
    }
}
