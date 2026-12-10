package mmt.standin.net.fabricmc.fabric.api.client.rendereregistry.v1;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;

/** Fabric API 0.42.0+1.16's two-argument renderer factory, adapted at registration in 0.36.0+1.17. */
@FunctionalInterface
public interface EntityRendererRegistry$Factory {
    EntityRenderer create(EntityRenderDispatcher dispatcher, EntityRendererRegistry$Context context);
}
