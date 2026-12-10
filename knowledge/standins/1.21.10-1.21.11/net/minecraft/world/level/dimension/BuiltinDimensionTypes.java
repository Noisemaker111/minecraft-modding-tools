package mmt.standin.net.minecraft.world.level.dimension;

import net.minecraft.resources.Identifier;

/**
 * 1.21.10's built-in rendering effect identifiers, from BuiltinDimensionTypes' initializer. 1.21.11 replaced
 * DimensionSpecialEffects with environment attributes. The legacy identifiers are still useful as values for code
 * that uses them to label the respective effects.
 */
public final class BuiltinDimensionTypes {

    private BuiltinDimensionTypes() {}

    public static Identifier OVERWORLD_EFFECTS() {
        return Identifier.withDefaultNamespace("overworld");
    }

    public static Identifier NETHER_EFFECTS() {
        return Identifier.withDefaultNamespace("the_nether");
    }

    public static Identifier END_EFFECTS() {
        return Identifier.withDefaultNamespace("the_end");
    }
}
