package mmt.standin.net.minecraft.core;

import java.util.ArrayDeque;
import java.util.Optional;
import mmt.standin.net.minecraft.world.level.block.state.BlockBehaviour$Properties;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderOwner;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

/**
 * 1.21.1's Registry.getOrCreateTag(TagKey), holderOwner(), register and registerForHolder on 1.21.2.
 *
 * Read from both releases: 1.21.1's MappedRegistry.getOrCreateTag(key) gave the registry's named set for the tag,
 * making an unbound one when the tag was not known yet, and bound every such set when tags loaded. 1.21.2 has no such call
 * on a registry: its named sets come from a HolderGetter, the registry's own lookup (get(key), which throws before tags
 * are bound) or its registration lookup, whose getOrThrow(key) is MappedRegistry.getOrCreateTagForRegistration(key): the
 * set kept for the tag across reloads, made unbound when new, bound by the next tag load (and to empty when the
 * built-in registries freeze). So the old set is the bound one when tags are bound, else that kept set.
 *
 * 1.21.2's Block and Item constructors also read the registry key from their properties ("Block id not set"), which
 * Blocks.register and Items.registerItem set with setId(key) before making the value. A 1.21.1 mod on any loader
 * (Fabric or NeoForge calling Registry.register directly) makes the value in the call's last argument
 * (Registry.register(BuiltInRegistries.BLOCK, id, new Block(Properties.of()))), after the registry and the key are
 * worked out. The port hands those to register$before as soon as they are (KeyFirst), pushing the key onto
 * BlockBehaviour$Properties.MAKING so properties made for the value take it (and preserving any outer key from a
 * surrounding DeferredRegister or nested Registry.register call); register itself restores the previous key.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): "Registry#getOrCreateTag, getTagNames, resetTags" removed; block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class Registry {

    private static final Object NONE = new Object();
    private static final ThreadLocal PREVIOUS = ThreadLocal.withInitial(ArrayDeque::new);

    private Registry() {}

    public static HolderSet.Named getOrCreateTag(net.minecraft.core.Registry self, TagKey key) {
        return tag(self, key);
    }

    public static HolderOwner holderOwner(net.minecraft.core.Registry self) {
        return self;
    }

    public static void register$before(net.minecraft.core.Registry registry, ResourceLocation id) {
        push(ResourceKey.create(registry.key(), id));
    }

    public static void register$before(net.minecraft.core.Registry registry, String id) {
        register$before(registry, ResourceLocation.parse(id));
    }

    public static void register$before(net.minecraft.core.Registry registry, ResourceKey key) {
        push(key);
    }

    public static void registerForHolder$before(net.minecraft.core.Registry registry, ResourceLocation id) {
        register$before(registry, id);
    }

    public static void registerForHolder$before(net.minecraft.core.Registry registry, ResourceKey key) {
        register$before(registry, key);
    }

    public static Object register(net.minecraft.core.Registry registry, ResourceLocation id, Object value) {
        try {
            return net.minecraft.core.Registry.register(registry, id, value);
        } finally {
            pop();
        }
    }

    public static Object register(net.minecraft.core.Registry registry, String id, Object value) {
        try {
            return net.minecraft.core.Registry.register(registry, id, value);
        } finally {
            pop();
        }
    }

    public static Object register(net.minecraft.core.Registry registry, ResourceKey key, Object value) {
        try {
            return net.minecraft.core.Registry.register(registry, key, value);
        } finally {
            pop();
        }
    }

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceLocation id, Object value) {
        try {
            return net.minecraft.core.Registry.registerForHolder(registry, id, value);
        } finally {
            pop();
        }
    }

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceKey key, Object value) {
        try {
            return net.minecraft.core.Registry.registerForHolder(registry, key, value);
        } finally {
            pop();
        }
    }

    static void push(ResourceKey key) {
        ArrayDeque stack = (ArrayDeque) PREVIOUS.get();
        Object was = BlockBehaviour$Properties.MAKING.get();
        stack.push(was == null ? NONE : was);
        BlockBehaviour$Properties.MAKING.set(key);
    }

    static void pop() {
        ArrayDeque stack = (ArrayDeque) PREVIOUS.get();
        if (stack.isEmpty()) {
            return;
        }
        Object was = stack.pop();
        if (was == NONE) {
            BlockBehaviour$Properties.MAKING.remove();
        } else {
            BlockBehaviour$Properties.MAKING.set(was);
        }
    }

    static HolderSet.Named tag(net.minecraft.core.Registry registry, TagKey key) {
        try {
            Optional bound = registry.get(key);
            if (bound.isPresent()) {
                return (HolderSet.Named) bound.get();
            }
        } catch (IllegalStateException unbound) {
            // tags not bound yet: the kept set below is bound when they are
        }
        if (registry instanceof MappedRegistry mapped) {
            return mapped.getOrCreateTagForRegistration(key);
        }
        return registry.getOrThrow(key);
    }
}
