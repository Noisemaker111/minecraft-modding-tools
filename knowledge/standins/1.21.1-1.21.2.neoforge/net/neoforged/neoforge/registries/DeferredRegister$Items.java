package mmt.standin.net.neoforged.neoforge.registries;

import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredItem;

/**
 * 1.21.1's DeferredRegister.Items.register(name, supplier) and register(name, factory) on 1.21.2.
 *
 * Read from both releases: both call the mod's supplier when the registry event registers the item, as
 * DeferredRegister.register does (that stand-in says why it runs while the key is known); 1.21.2's registerItem sets the
 * item's key on its properties before making it, register leaves that to the mod.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class DeferredRegister$Items {

    private DeferredRegister$Items() {}

    public static DeferredItem register(net.neoforged.neoforge.registries.DeferredRegister.Items self, String name, Supplier supplier) {
        return self.register(name, (Function) id -> DeferredRegister.making(self, (ResourceLocation) id, supplier));
    }

    public static DeferredItem register(net.neoforged.neoforge.registries.DeferredRegister.Items self, String name, Function factory) {
        return self.register(name, (Function) id -> DeferredRegister.making(self, (ResourceLocation) id, () -> factory.apply(id)));
    }
}
