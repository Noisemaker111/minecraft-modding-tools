package mmt.standin.net.minecraft.world.level.storage.loot;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootTable;

/** 1.20.4's resource-location lookup through the loot data manager. */
public interface LootDataResolver {

    LootTable getLootTable(ResourceLocation id);
}
