package mmt.standin.net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import mmt.standin.net.minecraft.data.tags.TagAppender;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.minecraft.data.tags.BlockItemTagAppender;
import net.minecraft.references.BlockItemId;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

/**
 * Fabric API 0.155.4's ItemTagsProvider inherited valueLookupBuilder and mapped each item to its holder's key.
 * Fabric API 0.161.1 keeps the constructors, block-tag copying and key-based builder, alongside the tag changes
 * in the NeoForge 26.2 primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md).
 */
public abstract class FabricTagsProvider$ItemTagsProvider extends FabricTagsProvider.ItemTagsProvider {

    public FabricTagsProvider$ItemTagsProvider(FabricPackOutput output, CompletableFuture lookup) {
        super(output, lookup);
    }

    public FabricTagsProvider$ItemTagsProvider(FabricPackOutput output, CompletableFuture lookup,
            FabricTagsProvider.BlockTagsProvider blocks) {
        super(output, lookup, blocks);
    }

    protected net.minecraft.data.tags.TagAppender valueLookupBuilder(TagKey key) {
        return TagAppender.map(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(key)),
            item -> ((Item) item).builtInRegistryHolder().key());
    }

    @Override
    public BlockItemTagAppender builder(TagKey key) {
        return new BlockItemTagAppender(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(key))) {
            @Override
            public ResourceKey convertElement(BlockItemId item) {
                return item.item();
            }
        };
    }
}
