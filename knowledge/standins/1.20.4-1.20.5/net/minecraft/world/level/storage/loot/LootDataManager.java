package mmt.standin.net.minecraft.world.level.storage.loot;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * The 1.20.4 loot table lookup on 1.20.5's reloadable registries. Both releases return LootTable.EMPTY for a missing ID.
 * The old manager represented one reload's data, as does the Holder returned by reloadableRegistries().
 */
public final class LootDataManager implements LootDataResolver {

    private final ReloadableServerRegistries.Holder registries;

    public LootDataManager(ReloadableServerRegistries.Holder registries) {
        this.registries = registries;
    }

    @Override
    public LootTable getLootTable(ResourceLocation id) {
        return registries.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id));
    }
}
