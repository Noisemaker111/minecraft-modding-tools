package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;

/**
 * 1.21.1's LivingEntityRenderer.getShadowRadius, render, and getOverlayCoords(LivingEntity, float) on 1.21.2.
 *
 * Read from both releases: 1.21.2 changed LivingEntityRenderer.getShadowRadius, render, and getOverlayCoords to take
 * LivingEntityRenderState. Creating the render state via createRenderState(entity, partialTick) delegates to the real
 * 1.21.2 methods; getOverlayCoords computes the exact same OverlayTexture.pack(u, hurtTime > 0 || deathTime > 0).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): LivingEntityRenderer methods now take LivingEntityRenderState.
 */
public final class LivingEntityRenderer {

    private LivingEntityRenderer() {}

    public static float getShadowRadius(net.minecraft.client.renderer.entity.LivingEntityRenderer self, LivingEntity entity) {
        return self.getShadowRadius((LivingEntityRenderState) self.createRenderState(entity, 1.0F));
    }

    public static void render(net.minecraft.client.renderer.entity.LivingEntityRenderer self, LivingEntity entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        self.render((LivingEntityRenderState) self.createRenderState(entity, partialTick), poseStack, bufferSource, packedLight);
    }

    public static int getOverlayCoords(LivingEntity entity, float u) {
        return OverlayTexture.pack(OverlayTexture.u(u), OverlayTexture.v(entity.hurtTime > 0 || entity.deathTime > 0));
    }
}
