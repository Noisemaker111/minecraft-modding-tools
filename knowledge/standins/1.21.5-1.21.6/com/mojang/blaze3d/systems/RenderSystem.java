package mmt.standin.com.mojang.blaze3d.systems;

import net.minecraft.util.ARGB;

/**
 * 1.21.5's RenderSystem on 1.21.6.
 *
 * Read from both releases: 1.21.5's enableScissor(x, y, width, height) and disableScissor() set RenderSystem.SCISSOR_STATE,
 * which RenderType.draw read to clip its render pass. 1.21.6 keeps the same ScissorState for render type draws behind
 * enableScissorForRenderTypeDraws(x, y, width, height), disableScissorForRenderTypeDraws() and
 * getScissorStateForRenderTypeDraws(), which RenderType.draw reads the same way; the GUI clips with its own scissor stack.
 * The old RenderSystem also kept four shader color multipliers, initially white. The old GUI shaders multiplied their
 * vertex colors by those multipliers. The new GUI captures the color of each blit and colored rectangle in its render
 * state, so the GUI stand-in folds the legacy tint into the submitted vertex color. Other drawing paths need their own
 * color submission; 1.21.6 has no global shader color setter.
 *
 * Agrees with NeoForge's 1.21.5 -> 1.21.6 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0): "enableScissor, disableScissor -> enableScissorForRenderTypeDraws, disableScissorForRenderTypeDraws, not one to one".
 */
public final class RenderSystem {

    private static final float[] SHADER_COLOR = {1.0F, 1.0F, 1.0F, 1.0F};

    private RenderSystem() {}

    public static void enableScissor(int x, int y, int width, int height) {
        com.mojang.blaze3d.systems.RenderSystem.enableScissorForRenderTypeDraws(x, y, width, height);
    }

    public static void disableScissor() {
        com.mojang.blaze3d.systems.RenderSystem.disableScissorForRenderTypeDraws();
    }

    public static void setShaderColor(float red, float green, float blue, float alpha) {
        float[] color = getShaderColor();
        color[0] = red;
        color[1] = green;
        color[2] = blue;
        color[3] = alpha;
    }

    public static float[] getShaderColor() {
        com.mojang.blaze3d.systems.RenderSystem.assertOnRenderThread();
        return SHADER_COLOR;
    }

    // Package relocation keeps this helper with the caller's legacy state.
    public static final class GuiTint {
        private GuiTint() {}

        public static int apply(int color) {
            return ARGB.color(channel(ARGB.alpha(color), SHADER_COLOR[3]), channel(ARGB.red(color), SHADER_COLOR[0]),
                channel(ARGB.green(color), SHADER_COLOR[1]), channel(ARGB.blue(color), SHADER_COLOR[2]));
        }

        private static int channel(int value, float multiplier) {
            return Math.clamp(Math.round(value * multiplier), 0, 255);
        }
    }
}
