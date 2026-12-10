package mmt.standin.net.minecraft.core.registries;

import net.minecraft.core.Registry;

/**
 * Mojang's 1.20.6 and 1.21 BuiltInRegistries both expose the built-in decorated pot
 * pattern registry. The 1.21 field and its registry key use the singular spelling.
 */
public final class BuiltInRegistries {
    private BuiltInRegistries() {}

    public static Registry DECORATED_POT_PATTERNS() {
        return net.minecraft.core.registries.BuiltInRegistries.DECORATED_POT_PATTERN;
    }
}
