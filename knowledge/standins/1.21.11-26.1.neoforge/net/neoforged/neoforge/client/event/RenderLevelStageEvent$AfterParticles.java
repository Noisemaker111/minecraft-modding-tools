package mmt.standin.net.neoforged.neoforge.client.event;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent.AfterTranslucentParticles;
import org.joml.Matrix4f;

/**
 * NeoForge 21.11.48 posted AfterParticles after the particle pass. NeoForge 26.1.0.19-beta
 * posts AfterTranslucentParticles after the last particle pass. Its constructor takes the same
 * inputs, with the model-view matrix widened to the read-only Matrix4fc interface.
 * Use the native event type so NeoForge dispatches its actual event to legacy listener signatures.
 */
public final class RenderLevelStageEvent$AfterParticles {

    private RenderLevelStageEvent$AfterParticles() {}

    public static AfterTranslucentParticles init(LevelRenderer renderer, LevelRenderState state, PoseStack poses,
            Matrix4f modelView, Iterable sections) {
        return new AfterTranslucentParticles(renderer, state, poses, modelView, sections);
    }
}
