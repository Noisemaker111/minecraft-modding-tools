package mmt.standin.net.minecraft.core;

import mmt.standin.net.minecraft.world.level.block.state.BlockBehaviour$Properties;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.1's Registry.register and registerForHolder on 1.21.2: the value made knowing its key (a part of the Registry
 * stand-in, for Fabric mods, which register what they make with these calls).
 *
 * Read from both releases: 1.21.2's Block and Item constructors read the registry key from their properties ("Block id
 * not set"), which Blocks.register and Items.registerItem set with setId(key) before making the value. A 1.21.1 mod makes
 * the value in the call's last argument (Registry.register(BuiltInRegistries.BLOCK, id, new Block(Properties.of()))),
 * after the registry and the key are worked out. The port hands those to register$before as soon as they are (KeyFirst),
 * which puts the key in BlockBehaviour$Properties.MAKING, so the properties made for the value take it, as the NeoForge
 * stand-in of DeferredRegister.register does around a mod's supplier; register itself takes the key back out.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class Registry$Fabric {

    private Registry$Fabric() {}

    public static void register$before(net.minecraft.core.Registry registry, ResourceLocation id) {
        BlockBehaviour$Properties.MAKING.set(ResourceKey.create(registry.key(), id));
    }

    public static void register$before(net.minecraft.core.Registry registry, String id) {
        register$before(registry, ResourceLocation.parse(id));
    }

    public static void register$before(net.minecraft.core.Registry registry, ResourceKey key) {
        BlockBehaviour$Properties.MAKING.set(key);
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
            BlockBehaviour$Properties.MAKING.remove();
        }
    }

    public static Object register(net.minecraft.core.Registry registry, String id, Object value) {
        try {
            return net.minecraft.core.Registry.register(registry, id, value);
        } finally {
            BlockBehaviour$Properties.MAKING.remove();
        }
    }

    public static Object register(net.minecraft.core.Registry registry, ResourceKey key, Object value) {
        try {
            return net.minecraft.core.Registry.register(registry, key, value);
        } finally {
            BlockBehaviour$Properties.MAKING.remove();
        }
    }

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceLocation id, Object value) {
        try {
            return net.minecraft.core.Registry.registerForHolder(registry, id, value);
        } finally {
            BlockBehaviour$Properties.MAKING.remove();
        }
    }

    public static Holder.Reference registerForHolder(net.minecraft.core.Registry registry, ResourceKey key, Object value) {
        try {
            return net.minecraft.core.Registry.registerForHolder(registry, key, value);
        } finally {
            BlockBehaviour$Properties.MAKING.remove();
        }
    }
}
