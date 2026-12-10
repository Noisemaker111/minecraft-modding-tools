package mmt.standin.net.minecraft.world.level.block.state;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;

/**
 * 1.21.1's BlockBehaviour.getLootTable() returning ResourceKey<LootTable> on 1.21.2.
 *
 * Read from both releases: 1.21.1's BlockBehaviour.getLootTable() always returned a ResourceKey<LootTable>
 * (BuiltInLootTables.EMPTY when noLootTable() was set). 1.21.2 changed it to return Optional<ResourceKey<LootTable>>,
 * empty when the block has no loot table. Returning the present key or minecraft:empty preserves 1.21.1's contract.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BlockBehaviour#getLootTable now returns Optional<ResourceKey<LootTable>>.
 */
public final class BlockBehaviour {

    private static final ResourceKey EMPTY = ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace("empty"));

    private BlockBehaviour() {}

    public static ResourceKey getLootTable(net.minecraft.world.level.block.state.BlockBehaviour self) {
        Optional table = self.getLootTable();
        return table.isPresent() ? (ResourceKey) table.get() : EMPTY;
    }

    public static void neighborChanged(net.minecraft.world.level.block.state.BlockBehaviour self, BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        self.neighborChanged(state, level, pos, neighborBlock, ExperimentalRedstoneUtils.initialOrientation(level, null, null), movedByPiston);
    }
}
