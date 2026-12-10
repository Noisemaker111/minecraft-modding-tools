package mmt.standin.net.minecraft.client.renderer.entity;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;

/** The 1.16.5 constructor supplies the same model and shadow radius to 1.17, which also needs the renderer context. */
public abstract class LivingEntityRenderer extends net.minecraft.client.renderer.entity.LivingEntityRenderer {
    public LivingEntityRenderer(EntityRenderDispatcher dispatcher, EntityModel model, float shadowRadius) {
        super(EntityRenderer.context(dispatcher), model, shadowRadius);
    }
}
