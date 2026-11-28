package mmt.standin.net.minecraft.core;

import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Holder;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.19.3's Registry.registerForHolder(registry, key or id, value) on 1.19.2.
 *
 * Read from both releases: 1.19.3's registers the value with a stable lifecycle and gives back the registry's reference
 * holder for it: ((WritableRegistry) registry).register(key, value, Lifecycle.stable()). 1.19.2's Registry.register
 * makes the same call and drops what it gives back, which in 1.19.2's MappedRegistry is the same reference holder;
 * this makes that call and gives it back.
 */
public final class Registry {

    private Registry() {}

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceKey key, Object value) {
        return (Holder.Reference) ((WritableRegistry) registry).register(key, value, Lifecycle.stable());
    }

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceLocation id, Object value) {
        return registerForHolder(registry, ResourceKey.create(registry.key(), id), value);
    }
}
