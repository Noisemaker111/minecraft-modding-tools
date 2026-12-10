package mmt.standin.net.minecraft.core;

import net.minecraft.core.Registry;

/**
 * 1.19.2's HolderLookup.forRegistry wrapped a registry and forwarded holder and tag lookups to it.
 * 1.19.3's Registry.asLookup exposes the registry's own lookup for the same holders and tags.
 */
public final class HolderLookup {

    private HolderLookup() {}

    public static net.minecraft.core.HolderLookup forRegistry(Registry registry) {
        return registry.asLookup();
    }
}
