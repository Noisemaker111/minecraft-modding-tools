package mmt.standin.net.fabricmc.fabric.api.datagen.v1.provider;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import mmt.standin.net.minecraft.data.tags.TagAppender;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

/**
 * Fabric API 0.155.4's intrinsic tag provider on 0.161.1. The old provider called the same key-based builder
 * as FabricTagsProvider#builder, then applied its supplied value-to-key mapping. The new FabricTagsProvider
 * retains the key-based builder and drops the intrinsic subclass, alongside vanilla's switch to resource keys
 * described in NeoForge's 26.2 primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0).
 */
public abstract class FabricTagsProvider$FabricIntrinsicHolderTagsProvider extends FabricTagsProvider {
    private final Function valueToKey;

    protected FabricTagsProvider$FabricIntrinsicHolderTagsProvider(FabricPackOutput output, ResourceKey registry,
            CompletableFuture lookup, Function valueToKey) {
        super(output, registry, lookup);
        this.valueToKey = valueToKey;
    }

    protected net.minecraft.data.tags.TagAppender valueLookupBuilder(TagKey key) {
        return TagAppender.map(net.minecraft.data.tags.TagAppender.forBuilder(getOrCreateRawBuilder(key)), valueToKey);
    }
}
