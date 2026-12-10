package mmt.standin.com.mojang.blaze3d.platform;

import com.mojang.blaze3d.opengl.GlConst;

/**
 * 1.21.4's SourceFactor maps each blend factor to its OpenGL constant.
 * 1.21.5's GlStateManager takes those integers in _blendFuncSeparate. Its RenderPipeline
 * sets the blend state for render passes, as described in the NeoForge 1.21.5 primer.
 * https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md
 */
public enum GlStateManager$SourceFactor {
    CONSTANT_ALPHA(0x8003),
    CONSTANT_COLOR(0x8001),
    DST_ALPHA(GlConst.GL_DST_ALPHA),
    DST_COLOR(GlConst.GL_DST_COLOR),
    ONE(GlConst.GL_ONE),
    ONE_MINUS_CONSTANT_ALPHA(0x8004),
    ONE_MINUS_CONSTANT_COLOR(0x8002),
    ONE_MINUS_DST_ALPHA(GlConst.GL_ONE_MINUS_DST_ALPHA),
    ONE_MINUS_DST_COLOR(GlConst.GL_ONE_MINUS_DST_COLOR),
    ONE_MINUS_SRC_ALPHA(GlConst.GL_ONE_MINUS_SRC_ALPHA),
    ONE_MINUS_SRC_COLOR(GlConst.GL_ONE_MINUS_SRC_COLOR),
    SRC_ALPHA(GlConst.GL_SRC_ALPHA),
    SRC_ALPHA_SATURATE(0x0308),
    SRC_COLOR(GlConst.GL_SRC_COLOR),
    ZERO(GlConst.GL_ZERO);

    public final int value;

    GlStateManager$SourceFactor(int value) {
        this.value = value;
    }
}
