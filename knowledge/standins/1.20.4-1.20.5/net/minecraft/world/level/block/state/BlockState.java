package mmt.standin.net.minecraft.world.level.block.state;

import com.google.common.collect.ImmutableMap;
import com.mojang.serialization.MapCodec;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.world.level.block.Block;

/**
 * 1.20.4's BlockState(block, values, codec) constructor on 1.20.5.
 *
 * Read from both releases: 1.20.4's BlockState kept its property values as the ImmutableMap it was given, in the
 * properties' order; 1.20.5's constructor takes them as a Reference2ObjectArrayMap, also kept as given. The same values
 * in the same order (the array map keeps insertion order), so the state is the one 1.20.4 made. Written as the old
 * class on the new one, so a mod's own subclass of BlockState makes its state through the old constructor too.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`net.minecraft.world.level.block.state.StateHolder#getValues` now returns a regular `Map` as it stores an `Reference2ObjectArrayMap`".
 */
public class BlockState extends net.minecraft.world.level.block.state.BlockState {

    public BlockState(Block block, ImmutableMap values, MapCodec codec) {
        super(block, new Reference2ObjectArrayMap(values), codec);
    }

    public static net.minecraft.world.level.block.state.BlockState init(Block block, ImmutableMap values, MapCodec codec) {
        return new net.minecraft.world.level.block.state.BlockState(block, new Reference2ObjectArrayMap(values), codec);
    }
}
