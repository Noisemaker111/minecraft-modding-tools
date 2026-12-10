package mmt.standin.net.minecraft.world.level.block.state;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

/**
 * 1.21.1's BlockBehaviour.Properties.dropsLike(Block), of(), ofFullCopy and ofLegacyCopy on 1.21.2.
 *
 * Read from both releases: 1.21.1's dropsLike(block) copied the target block's loot table onto these properties.
 * 1.21.2 renamed this to overrideLootTable(block.getLootTable()).
 *
 * 1.21.2's BlockBehaviour constructor reads the block's registry id from its properties (effectiveDescriptionId,
 * effectiveDrops: "Block id not set" when there is none), which Blocks.register sets with setId(key) before it makes the
 * block. 1.21.1's constructor read no id (the description id and the loot table came from the registry once the block
 * was in it), so a 1.21.1 mod's properties never have one. Where a loader's deferred registration is making the value
 * for a key on this thread (MAKING, which the NeoForge stand-in of DeferredRegister.register sets around the mod's
 * supplier), the properties made get that key, as Blocks.register gives it; anywhere else they are as the new release
 * makes them.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): Properties#dropsLike -> Properties#overrideLootTable(Optional); block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class BlockBehaviour$Properties {

    /**
     * The registry key (a ResourceKey) whose value a loader's deferred registration is making on this thread, or nothing.
     * Each ported jar carries its own copy of the stand-ins, and a library often registers what its mod's code makes
     * (handcrafted's blocks through resourcefullib's DeferredRegister), so every copy finds the one ThreadLocal kept under
     * a system property.
     */
    public static final ThreadLocal MAKING = (ThreadLocal) System.getProperties().computeIfAbsent("mmt.standin.making", key -> new ThreadLocal());

    private BlockBehaviour$Properties() {}

    public static BlockBehaviour.Properties dropsLike(BlockBehaviour.Properties self, Block block) {
        return self.overrideLootTable(block.getLootTable());
    }

    public static BlockBehaviour.Properties of() {
        return withId(BlockBehaviour.Properties.of());
    }

    public static BlockBehaviour.Properties ofFullCopy(BlockBehaviour block) {
        return withId(BlockBehaviour.Properties.ofFullCopy(block));
    }

    public static BlockBehaviour.Properties ofLegacyCopy(BlockBehaviour block) {
        return withId(BlockBehaviour.Properties.ofLegacyCopy(block));
    }

    static BlockBehaviour.Properties withId(BlockBehaviour.Properties properties) {
        Object key = MAKING.get();
        if (key instanceof ResourceKey making && making.isFor(Registries.BLOCK)) {
            properties.setId(making);
        }
        return properties;
    }
}
