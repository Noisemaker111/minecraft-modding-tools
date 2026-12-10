package mmt.standin.net.minecraft.client.renderer.chunk;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;

/**
 * 26.2's ChunkSectionLayer.pipeline() returned the pipeline for separate chunk draws. In 26.3
 * LevelRenderer uses pipeline(false) for that pipeline. The NeoForge 26.3 primer says the new boolean
 * selects "whether to use a pipeline with multidraw calls".
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class ChunkSectionLayer {

    private ChunkSectionLayer() {}

    public static RenderPipeline pipeline(net.minecraft.client.renderer.chunk.ChunkSectionLayer self) {
        return self.pipeline(false);
    }
}
