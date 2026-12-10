package mmt.standin.net.neoforged.neoforge.registries;

import java.util.function.Function;
import java.util.function.Supplier;
import mmt.standin.net.minecraft.world.level.block.state.BlockBehaviour$Properties;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;

/**
 * 1.21.1's DeferredRegister.register(name, supplier) and register(name, factory) on 1.21.2: the value made knowing its key.
 *
 * Read from both releases: both releases' DeferredRegister call the mod's supplier when the registry event registers
 * the key namespace:name. 1.21.2's Block and Item constructors need that key in their properties (setId), which a 1.21.1
 * supplier never sets; 1.21.2's DeferredRegister.Blocks.registerBlock and Items.registerItem set it before calling the
 * mod's factory. Here the supplier runs while BlockBehaviour$Properties.MAKING holds the key, so the properties it makes
 * (Properties.of(), new Item.Properties(): their stand-ins) take it.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class DeferredRegister {

    private DeferredRegister() {}

    public static DeferredHolder register(net.neoforged.neoforge.registries.DeferredRegister self, String name, Supplier supplier) {
        return self.register(name, (Function) id -> making(self, (ResourceLocation) id, supplier));
    }

    public static DeferredHolder register(net.neoforged.neoforge.registries.DeferredRegister self, String name, Function factory) {
        return self.register(name, (Function) id -> making(self, (ResourceLocation) id, () -> factory.apply(id)));
    }

    /** What supplier makes, made while MAKING holds the key of the value: self's registry, id. */
    static Object making(net.neoforged.neoforge.registries.DeferredRegister self, ResourceLocation id, Supplier supplier) {
        ThreadLocal making = BlockBehaviour$Properties.MAKING;
        Object was = making.get();
        making.set(ResourceKey.create(self.getRegistryKey(), id));
        try {
            return supplier.get();
        } finally {
            making.set(was);
        }
    }
}
