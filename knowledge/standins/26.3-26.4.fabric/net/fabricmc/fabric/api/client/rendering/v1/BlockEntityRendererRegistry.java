package mmt.standin.net.fabricmc.fabric.api.client.rendering.v1;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * Fabric API's BlockEntityRendererRegistry.register on 26.4.
 *
 * Read from both releases: Fabric API for 26.3 has the class, and for 26.4 has none, as the game keeps the providers in
 * the registry BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, which Fabric keeps open while mods' client code starts.
 */
public final class BlockEntityRendererRegistry {

    private BlockEntityRendererRegistry() {}

    public static void register(BlockEntityType type, BlockEntityRendererProvider provider) {
        Registry.register((Registry) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
    }
}
