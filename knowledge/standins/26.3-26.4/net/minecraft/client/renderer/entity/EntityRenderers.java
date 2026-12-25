package mmt.standin.net.minecraft.client.renderer.entity;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

/**
 * 26.3's EntityRenderers.register on 26.4.
 *
 * Read from both releases: 26.3 put the provider in EntityRenderers' own map under the entity type. 26.4 keeps them in
 * the registry BuiltInClientRegistries.ENTITY_RENDERER, keyed by the entity type's id (EntityRenderers.entityKey).
 * Replacing a renderer the game registers replaced it in 26.3; a registry refuses it, and says so.
 */
public final class EntityRenderers {

    private EntityRenderers() {}

    public static void register(EntityType type, EntityRendererProvider provider) {
        Registry.register((Registry) BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type), provider);
    }
}
