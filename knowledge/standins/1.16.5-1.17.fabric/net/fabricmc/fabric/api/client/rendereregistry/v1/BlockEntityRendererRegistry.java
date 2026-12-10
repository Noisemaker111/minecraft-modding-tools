package mmt.standin.net.fabricmc.fabric.api.client.rendereregistry.v1;

import java.util.function.Function;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntityType;

/** Fabric API 0.36.0+1.17 passes its renderer provider a context. The 0.42.0+1.16 factory took the dispatcher. */
public final class BlockEntityRendererRegistry {
    private BlockEntityRendererRegistry() {}

    public static void register(net.fabricmc.fabric.api.client.rendereregistry.v1.BlockEntityRendererRegistry registry,
                                BlockEntityType type, Function factory) {
        registry.register(type, context -> (BlockEntityRenderer) factory.apply(context.getBlockEntityRenderDispatcher()));
    }
}
