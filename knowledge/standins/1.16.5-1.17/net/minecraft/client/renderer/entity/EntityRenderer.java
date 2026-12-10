package mmt.standin.net.minecraft.client.renderer.entity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRendererProvider;

/** 1.16.5 passed the dispatcher to a renderer. In 1.17 it travels with the font and render resources. */
public abstract class EntityRenderer extends net.minecraft.client.renderer.entity.EntityRenderer {
    protected EntityRenderer(EntityRenderDispatcher dispatcher) {
        super(context(dispatcher));
    }

    static EntityRendererProvider.Context context(EntityRenderDispatcher dispatcher) {
        Minecraft minecraft = Minecraft.getInstance();
        return new EntityRendererProvider.Context(dispatcher, minecraft.getItemRenderer(), minecraft.getResourceManager(),
            minecraft.getEntityModels(), minecraft.font);
    }
}
