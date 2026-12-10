package mmt.standin.net.neoforged.neoforge.registries;

import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.registries.DeferredBlock;

/**
 * 1.21.1's DeferredRegister.Blocks.register(name, supplier), register(name, factory), registerBlock(name, factory) and
 * registerSimpleBlock(name) on 1.21.2.
 *
 * Read from both releases: register calls the mod's supplier when the registry event registers the block, as
 * DeferredRegister.register does (that stand-in says why it runs while the key is known). 1.21.1's registerBlock(name,
 * factory) was registerBlock(name, factory, BlockBehaviour.Properties.of()) and registerSimpleBlock(name) was
 * registerSimpleBlock(name, BlockBehaviour.Properties.of()); 1.21.2 keeps only the forms taking the properties, which set
 * the block's key on them before making it.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): block and item properties now need the registry key set (setId) before the block or item is made.
 */
public final class DeferredRegister$Blocks {

    private DeferredRegister$Blocks() {}

    public static DeferredBlock register(net.neoforged.neoforge.registries.DeferredRegister.Blocks self, String name, Supplier supplier) {
        return self.register(name, (Function) id -> DeferredRegister.making(self, (ResourceLocation) id, supplier));
    }

    public static DeferredBlock register(net.neoforged.neoforge.registries.DeferredRegister.Blocks self, String name, Function factory) {
        return self.register(name, (Function) id -> DeferredRegister.making(self, (ResourceLocation) id, () -> factory.apply(id)));
    }

    public static DeferredBlock registerBlock(net.neoforged.neoforge.registries.DeferredRegister.Blocks self, String name, Function factory) {
        return self.registerBlock(name, factory, BlockBehaviour.Properties.of());
    }

    public static DeferredBlock registerSimpleBlock(net.neoforged.neoforge.registries.DeferredRegister.Blocks self, String name) {
        return self.registerSimpleBlock(name, BlockBehaviour.Properties.of());
    }
}
