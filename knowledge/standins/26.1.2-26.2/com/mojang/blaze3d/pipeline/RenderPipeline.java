package mmt.standin.com.mojang.blaze3d.pipeline;

import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * 26.1.2's only vertex format is 26.2's format for binding 0, the binding PreparedRenderType uses for its
 * vertex stream. The 26.2 NeoForge primer (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md,
 * CC BY 4.0) names "getVertexFormat replaced by getVertexFormatBinding, taking in the bound index".
 */
public final class RenderPipeline {

    private RenderPipeline() {}

    public static VertexFormat getVertexFormat(com.mojang.blaze3d.pipeline.RenderPipeline self) {
        return self.getVertexFormatBinding(0);
    }
}
