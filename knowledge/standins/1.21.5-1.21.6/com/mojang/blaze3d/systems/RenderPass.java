package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.systems.ScissorState;

/**
 * 1.21.5's indexed draw and scissor-state overloads on 1.21.6.
 *
 * Read from both releases: 1.21.5's GlRenderPass.drawIndexed issued a single indexed draw with no vertex base offset.
 * 1.21.6's GlCommandEncoder.drawFromBuffers receives that base before the old first index and count, with instance
 * count last. The old scissor overload copied the rectangle or the disabled flag into the pass, which the new integer
 * overload and disableScissor still do. See the RenderPass section of NeoForge's 1.21.6 primer
 * (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0).
 */
public final class RenderPass {

    private RenderPass() {}

    public static void drawIndexed(com.mojang.blaze3d.systems.RenderPass self, int firstIndex, int indexCount) {
        self.drawIndexed(0, firstIndex, indexCount, 1);
    }

    public static void enableScissor(com.mojang.blaze3d.systems.RenderPass self, ScissorState state) {
        if (state.enabled()) {
            self.enableScissor(state.x(), state.y(), state.width(), state.height());
        } else {
            self.disableScissor();
        }
    }
}
