package mmt.standin.net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import mmt.standin.net.minecraft.data.tags.TagAppender;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.minecraft.data.tags.BlockItemTagAppender;
import net.minecraft.references.BlockItemId;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Fabric API 0.155.4's BlockTagsProvider inherited valueLookupBuilder and mapped each block to its holder's key.
 * Fabric API 0.161.1 keeps the constructor and key-based builder but drops the inherited mapper, matching
 * vanilla's tag changes in the NeoForge 26.2 primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md).
 */
public abstract class FabricTagsProvider$BlockTagsProvider extends FabricTagsProvider.BlockTagsProvider {

    public FabricTagsProvider$BlockTagsProvider(FabricPackOutput output, CompletableFuture lookup) {
        super(output, lookup);
    }

    protected net.minecraft.data.tags.TagAppender valueLookupBuilder(TagKey key) {
        return TagAppender.map(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(key)),
            block -> ((Block) block).builtInRegistryHolder().key());
    }

    @Override
    public BlockItemTagAppender builder(TagKey key) {
        return new BlockItemTagAppender(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(key))) {
            @Override
            public ResourceKey convertElement(BlockItemId item) {
                return item.block();
            }
        };
    }
}
