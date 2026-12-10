package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;

/**
 * 26.2's RenderPass accepted a pipeline definition. 26.3's PreparedRenderType resolves that definition
 * through RenderSystem's active pipeline cache before setting it on the RenderPearl pass.
 * The NeoForge 26.3 primer says "setPipeline now takes in a CompiledRenderPipeline instead of the RenderPipeline".
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class RenderPass {

    private RenderPass() {}

    public static void setPipeline(com.mojang.renderpearl.api.commands.RenderPass self, RenderPipeline pipeline) {
        self.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
    }
}
