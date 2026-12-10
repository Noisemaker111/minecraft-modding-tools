package mmt.standin.com.mojang.blaze3d.pipeline;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;

/** 1.16.5's sized render target constructor became 1.17's TextureTarget constructor. */
public class RenderTarget extends com.mojang.blaze3d.pipeline.RenderTarget {
    public RenderTarget(int width, int height, boolean useDepth, boolean clearError) {
        super(useDepth);
        RenderSystem.assertThread(RenderSystem::isOnRenderThreadOrInit);
        resize(width, height, clearError);
    }

    public static com.mojang.blaze3d.pipeline.RenderTarget init(int width, int height, boolean useDepth, boolean clearError) {
        return new TextureTarget(width, height, useDepth, clearError);
    }
}
