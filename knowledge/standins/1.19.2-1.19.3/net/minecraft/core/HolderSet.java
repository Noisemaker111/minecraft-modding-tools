package mmt.standin.net.minecraft.core;

import net.minecraft.core.Registry;

/**
 * 1.19.2's HolderSet registry ownership check on 1.19.3. The old named set compared registries by identity;
 * the new set checks its HolderOwner against the supplied registry's lookup, which owns its named sets.
 * The direct set accepts any owner, as it accepted any registry before.
 */
public final class HolderSet {

    private HolderSet() {}

    public static boolean isValidInRegistry(net.minecraft.core.HolderSet self, Registry registry) {
        return self.canSerializeIn(registry == null ? null : registry.asLookup());
    }
}
