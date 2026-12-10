package mmt.standin.net.minecraft.world.level.storage.loot;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.1's BuiltInLootTables.EMPTY on 1.21.2.
 *
 * Read from both releases: 1.21.1 defined BuiltInLootTables.EMPTY as ResourceKey(LOOT_TABLE, minecraft:empty). 1.21.2
 * removed EMPTY in favor of Optional<ResourceKey<LootTable>>.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BuiltInLootTables.EMPTY was removed.
 */
public final class BuiltInLootTables {

    private static final ResourceKey EMPTY = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("empty"));

    private BuiltInLootTables() {}

    public static ResourceKey EMPTY() {
        return EMPTY;
    }
}
