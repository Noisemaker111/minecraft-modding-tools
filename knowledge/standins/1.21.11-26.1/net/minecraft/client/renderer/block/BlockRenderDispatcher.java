package mmt.standin.net.minecraft.client.renderer.block;

import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The 1.21.11 dispatcher looked up block state models through BlockModelShaper and was carried by
 * EntityRendererProvider.Context. The NeoForge 26.1 primer names BlockStateModelSet and
 * BlockModelResolver as their replacements. Resolve each lookup against the manager's current
 * model set, which the game replaces on resource reload.
 */
public final class BlockRenderDispatcher {

    private final ModelManager models;
    private final BlockModelResolver resolver;

    public BlockRenderDispatcher(ModelManager models) {
        this.models = models;
        this.resolver = new BlockModelResolver(models);
    }

    public BlockStateModel getBlockModel(BlockState state) {
        return models.getBlockStateModelSet().get(state);
    }

    public BlockModelResolver resolver() {
        return resolver;
    }
}
