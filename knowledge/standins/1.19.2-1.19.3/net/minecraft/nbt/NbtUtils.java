package mmt.standin.net.minecraft.nbt;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.19.2's block state reader used the built-in block registry and read unknown blocks as air. 1.19.3 accepts
 * a block holder lookup, gives the same fallback, and applies the NBT properties through the block's state definition.
 */
public final class NbtUtils {

    private NbtUtils() {}

    public static BlockState readBlockState(CompoundTag tag) {
        return net.minecraft.nbt.NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag);
    }
}
