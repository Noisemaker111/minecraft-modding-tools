package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

/**
 * 1.20.4's EntityRenderer.renderNameTag(entity, name, pose, buffers, light) on 1.20.5.
 *
 * Read from both releases: 1.20.4 drew the name tag at entity.getNameTagOffsetY() above the entity. 1.20.5 draws it at
 * the entity's NAME_TAG attachment point, turned by the entity's view rotation at the frame's partial tick, which it now
 * takes as a last argument (EntityRenderer.render passes its partialTick). Called from outside render, the partial tick
 * of the frame being drawn is Minecraft.getFrameTime(), the value the game hands its renderers that frame.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`net.minecraft.client.renderer.entity.EntityRenderer#renderNameTag` now takes in a float representing the partial tick".
 */
public final class EntityRenderer {

    private EntityRenderer() {}

    public static void renderNameTag(net.minecraft.client.renderer.entity.EntityRenderer self, Entity entity, Component name, PoseStack pose, MultiBufferSource buffers, int light) {
        self.renderNameTag(entity, name, pose, buffers, light, Minecraft.getInstance().getFrameTime());
    }
}
