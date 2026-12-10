package mmt.standin.net.minecraft.tags;

import net.minecraft.core.Registry;
import net.minecraft.tags.TagCollection;

/** 1.16.5's four named collections are keyed by registry in 1.17. Missing collections are empty. */
public final class TagContainer {
    private TagContainer() {}

    public static TagCollection getBlocks(net.minecraft.tags.TagContainer tags) {
        return tags.getOrEmpty(Registry.BLOCK_REGISTRY);
    }

    public static TagCollection getItems(net.minecraft.tags.TagContainer tags) {
        return tags.getOrEmpty(Registry.ITEM_REGISTRY);
    }

    public static TagCollection getFluids(net.minecraft.tags.TagContainer tags) {
        return tags.getOrEmpty(Registry.FLUID_REGISTRY);
    }

    public static TagCollection getEntityTypes(net.minecraft.tags.TagContainer tags) {
        return tags.getOrEmpty(Registry.ENTITY_TYPE_REGISTRY);
    }
}
