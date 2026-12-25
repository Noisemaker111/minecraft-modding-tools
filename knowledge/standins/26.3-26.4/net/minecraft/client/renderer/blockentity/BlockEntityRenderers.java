package mmt.standin.net.minecraft.client.renderer.blockentity;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntityType;

/**
 * 26.3's BlockEntityRenderers.register on 26.4.
 *
 * Read from both releases: 26.3 put the provider in BlockEntityRenderers' own map under the block entity type. 26.4 keeps
 * them in the registry BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, keyed by the type's id
 * (BlockEntityRenderers.blockEntityKey). Replacing a renderer the game registers replaced it in 26.3; a registry refuses
 * it, and says so.
 */
public final class BlockEntityRenderers {

    private BlockEntityRenderers() {}

    public static void register(BlockEntityType type, BlockEntityRendererProvider provider) {
        Registry.register((Registry) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER, BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(type), provider);
    }
}
