package mmt.standin.com.mojang.blaze3d.pipeline;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * 26.2's TextureTarget constructor passed useDepth to RenderTarget, which allocated a D32_FLOAT
 * depth texture only when requested. 26.3's constructor takes the color and nullable depth
 * formats directly.
 *
 * The NeoForge 26.3 primer lists the nullable depth format replacing the boolean.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class TextureTarget {

    private TextureTarget() {}

    public static com.mojang.blaze3d.pipeline.TextureTarget init(
            String label, int width, int height, boolean useDepth, GpuFormat colorFormat) {
        return new com.mojang.blaze3d.pipeline.TextureTarget(
                label, width, height, colorFormat, useDepth ? GpuFormat.D32_FLOAT : null);
    }
}
