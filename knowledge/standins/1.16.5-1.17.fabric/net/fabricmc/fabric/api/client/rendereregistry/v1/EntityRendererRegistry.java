package mmt.standin.net.fabricmc.fabric.api.client.rendereregistry.v1;

import net.minecraft.world.entity.EntityType;

/**
 * Fabric API 0.36.0+1.17's register takes EntityRendererProvider. Supply the 0.42.0+1.16 factory
 * with its dispatcher and service context from the provider argument.
 */
public final class EntityRendererRegistry {
    private EntityRendererRegistry() {}

    public static void register(net.fabricmc.fabric.api.client.rendereregistry.v1.EntityRendererRegistry registry,
                                EntityType type, EntityRendererRegistry$Factory factory) {
        registry.register(type, context -> factory.create(context.getEntityRenderDispatcher(), new EntityRendererRegistry$Context(context)));
    }
}
