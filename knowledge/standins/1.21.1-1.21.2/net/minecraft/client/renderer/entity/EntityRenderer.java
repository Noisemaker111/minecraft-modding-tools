package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * 1.21.1's EntityRenderer Entity-taking render/getRenderOffset/renderNameTag methods on 1.21.2.
 *
 * Read from both releases: 1.21.2 replaced Entity parameters on EntityRenderer.render, getRenderOffset, and
 * renderNameTag with EntityRenderState (created and populated via EntityRenderer.createRenderState(Entity, float)).
 * Forwarding through createRenderState(entity, partialTick) delegates to the renderer's real 1.21.2 methods.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): EntityRenderer methods now take EntityRenderState.
 */
public final class EntityRenderer {

    private EntityRenderer() {}

    public static void render(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        EntityRenderState state = self.createRenderState(entity, partialTick);
        self.render(state, poseStack, bufferSource, packedLight);
    }

    public static Vec3 getRenderOffset(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, float partialTick) {
        return self.getRenderOffset(self.createRenderState(entity, partialTick));
    }

    public static void renderNameTag(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, Component displayName, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, float partialTick) {
        self.renderNameTag(self.createRenderState(entity, partialTick), displayName, poseStack, bufferSource, packedLight);
    }
}
