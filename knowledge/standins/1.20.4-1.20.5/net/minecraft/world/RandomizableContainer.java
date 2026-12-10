package mmt.standin.net.minecraft.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;

/**
 * Both releases set the named table and draw its seed only when the block entity is a randomizable container.
 * In 1.20.5 this method takes the loot-table key instead of the location. Use the same conversion for computed IDs
 * and IDs read through the BuiltInLootTables adapter.
 */
public final class RandomizableContainer {

    private RandomizableContainer() {}

    public static void setBlockEntityLootTable(BlockGetter level, RandomSource random, BlockPos pos, ResourceLocation id) {
        ResourceKey key = id == null ? null : ResourceKey.create(Registries.LOOT_TABLE, id);
        net.minecraft.world.RandomizableContainer.setBlockEntityLootTable(level, random, pos, key);
    }
}
