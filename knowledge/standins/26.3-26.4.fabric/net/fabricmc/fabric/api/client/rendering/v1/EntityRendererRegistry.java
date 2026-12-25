package mmt.standin.net.fabricmc.fabric.api.client.rendering.v1;

import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;

/**
 * Fabric API's EntityRendererRegistry.register on 26.4.
 *
 * Read from both releases: Fabric API for 26.3 has the class, and for 26.4 has none, as the game keeps the providers in
 * the registry BuiltInClientRegistries.ENTITY_RENDERER, which Fabric keeps open while mods' client code starts.
 */
public final class EntityRendererRegistry {

    private EntityRendererRegistry() {}

    public static void register(EntityType type, EntityRendererProvider provider) {
        Registry.register((Registry) BuiltInClientRegistries.ENTITY_RENDERER, BuiltInRegistries.ENTITY_TYPE.getKey(type), provider);
    }
}
