package mmt.standin.net.minecraft.data.tags;

import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.data.PackOutput;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

/**
 * 26.1.2's IntrinsicHolderTagsProvider on 26.2. Its old constructors passed the lookup and optional parent provider
 * to TagsProvider and kept the supplied key extractor for tag entries. 26.2 retains those base constructors and moves
 * tag builders to TagsProvider#tag, as noted by the NeoForge 26.2 primer, "Tags Provider Changes"
 * (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0).
 */
public abstract class IntrinsicHolderTagsProvider extends TagsProvider {
    private final Function keyExtractor;

    public IntrinsicHolderTagsProvider(PackOutput output, ResourceKey registry, CompletableFuture lookup, Function keyExtractor) {
        super(output, registry, lookup);
        this.keyExtractor = keyExtractor;
    }

    public IntrinsicHolderTagsProvider(PackOutput output, ResourceKey registry, CompletableFuture lookup,
            CompletableFuture parent, Function keyExtractor) {
        super(output, registry, lookup, parent);
        this.keyExtractor = keyExtractor;
    }

    @Override
    public net.minecraft.data.tags.TagAppender tag(TagKey key) {
        return TagAppender.map(super.tag(key), keyExtractor);
    }
}
