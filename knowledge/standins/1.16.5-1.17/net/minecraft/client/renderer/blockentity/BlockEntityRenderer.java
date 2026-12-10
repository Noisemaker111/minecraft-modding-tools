package mmt.standin.net.minecraft.client.renderer.blockentity;

import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;

/** Holds the dispatcher's state for subclasses of 1.16.5's renderer base. The 1.17 renderer is an interface. */
public abstract class BlockEntityRenderer implements net.minecraft.client.renderer.blockentity.BlockEntityRenderer {
    protected final BlockEntityRenderDispatcher renderer;

    public BlockEntityRenderer(BlockEntityRenderDispatcher dispatcher) {
        this.renderer = dispatcher;
    }
}
