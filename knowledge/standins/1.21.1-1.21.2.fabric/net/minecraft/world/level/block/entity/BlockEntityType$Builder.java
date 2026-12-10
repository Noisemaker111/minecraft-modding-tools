package mmt.standin.net.minecraft.world.level.block.entity;

import com.google.common.collect.ImmutableSet;
import com.mojang.datafixers.types.Type;
import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * 1.21.1's BlockEntityType.Builder on 1.21.2 (Fabric).
 *
 * Read from both releases: 1.21.1 constructed BlockEntityType through BlockEntityType.Builder.of(factory, blocks...)
 * and builder.build(dataType), storing ImmutableSet.copyOf(blocks). Vanilla 1.21.2 removed BlockEntityType.Builder and
 * the Type parameter, constructing BlockEntityType(factory, validBlocks) directly.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BlockEntityType$Builder was removed in vanilla 1.21.2 (kept only via NeoForge patches).
 */
public final class BlockEntityType$Builder {

    private final BlockEntityType.BlockEntitySupplier factory;
    private final Set validBlocks;

    private BlockEntityType$Builder(BlockEntityType.BlockEntitySupplier factory, Set validBlocks) {
        this.factory = factory;
        this.validBlocks = validBlocks;
    }

    public static BlockEntityType$Builder of(BlockEntityType.BlockEntitySupplier factory, Block[] blocks) {
        return new BlockEntityType$Builder(factory, ImmutableSet.copyOf(blocks));
    }

    public BlockEntityType build(Type dataType) {
        return new BlockEntityType(this.factory, this.validBlocks);
    }
}
