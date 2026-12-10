package mmt.standin.net.minecraft.world.level;

import net.minecraft.resources.ResourceKey;

/**
 * 1.20.4's Level.dimensionTypeId() on 1.20.5.
 *
 * Read from both releases: 1.20.4's Level kept dimensionTypeId, set in its constructor to the key of the dimension type
 * holder it was given (dimensionTypeRegistration.unwrapKey().orElseThrow(...)), and dimensionTypeId() gave it. 1.20.5
 * dropped the field and the method and keeps dimensionTypeRegistration(), that same holder; its key is the same key.
 *
 * NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0) lists `net.minecraft.world.level.Level#dimensionTypeId` among the removed members, with no replacement named.
 */
public final class Level {

    private Level() {}

    public static ResourceKey dimensionTypeId(net.minecraft.world.level.Level self) {
        return (ResourceKey) self.dimensionTypeRegistration().unwrapKey().orElseThrow();
    }
}
