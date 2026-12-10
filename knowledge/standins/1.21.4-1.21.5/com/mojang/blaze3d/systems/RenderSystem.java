package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.opengl.GlConst;
import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.vertex.Tesselator;
import mmt.standin.com.mojang.blaze3d.platform.GlStateManager$DestFactor;
import mmt.standin.com.mojang.blaze3d.platform.GlStateManager$SourceFactor;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.4's RenderSystem on 1.21.5.
 *
 * Read from both releases: 1.21.4's defaultBlendFunc() set the GL blend function (SRC_ALPHA, ONE_MINUS_SRC_ALPHA, ONE,
 * ZERO) for the draws after it, and setShaderTexture(i, location) put the texture manager's texture for location in
 * shader texture slot i. In 1.21.5, render passes obtain the blend function from their RenderPipeline. Immediate
 * OpenGL draws can still use the legacy factors through GlStateManager, which also tracks the state of render passes.
 * Slot i now holds a GpuTexture (RenderSystem.setShaderTexture(int, GpuTexture)), which a texture gives with getTexture().
 * 1.21.4's blendFunc(src, dst) set GL's blend function through GlStateManager._blendFunc (glBlendFunc, which sets the
 * colour and alpha factors alike, skipped when the cached state already matched); 1.21.5's GlStateManager (now in
 * com.mojang.blaze3d.opengl) keeps only _blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha) on the same cached state,
 * which GlCommandEncoder uses for a pipeline's blend. The old call is it with the same factors for colour and alpha, so
 * GL draws a mod makes itself blend as before, and the game's pipelines set their own blend before each draw as they do.
 * 1.21.4 also kept a separate render-thread Tesselator. 1.21.5 removes that accessor, but keeps the Tesselator
 * constructor and its buffer builder, so callers can still build meshes without sharing the game's singleton.
 *
 * Agrees with NeoForge's 1.21.4 -> 1.21.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.5/index.md, CC BY 4.0): "defaultBlendFunc is removed", "blendFunc, blendFuncSeparate, blendEquation is removed", "_blendFunc, _blendEquation is removed", "setShaderTexture now takes in a GpuTexture instead of a bind address", and the Render Pipeline Rework section: blending is set on the pipeline.
 */
public final class RenderSystem {

    private RenderSystem() {}

    private static final class RenderThreadTesselator {
        private static final Tesselator INSTANCE = new Tesselator();
    }

    public static Tesselator renderThreadTesselator() {
        com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();
        return RenderThreadTesselator.INSTANCE;
    }

    public static void defaultBlendFunc() {
        blendFuncSeparate(GlConst.GL_SRC_ALPHA, GlConst.GL_ONE_MINUS_SRC_ALPHA, GlConst.GL_ONE, GlConst.GL_ZERO);
    }

    public static void blendFunc(int src, int dst) {
        blendFuncSeparate(src, dst, src, dst);
    }

    public static void blendFunc(GlStateManager$SourceFactor src, GlStateManager$DestFactor dst) {
        blendFunc(src.value, dst.value);
    }

    public static void blendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();
        GlStateManager._blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
    }

    public static void blendFuncSeparate(
        GlStateManager$SourceFactor srcRgb, GlStateManager$DestFactor dstRgb,
        GlStateManager$SourceFactor srcAlpha, GlStateManager$DestFactor dstAlpha
    ) {
        blendFuncSeparate(srcRgb.value, dstRgb.value, srcAlpha.value, dstAlpha.value);
    }

    public static void setShaderTexture(int slot, ResourceLocation location) {
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(slot, Minecraft.getInstance().getTextureManager().getTexture(location).getTexture());
    }
}
