package mmt.standin.net.fabricmc.fabric.api.client.rendereregistry.v1;

import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.server.packs.resources.ReloadableResourceManager;

/**
 * Fabric API 0.42.0+1.16's context exposed the texture, resource and item render services.
 * Fabric API 0.36.0+1.17 delegates the factory call to the game's EntityRendererProvider.Context.
 */
public final class EntityRendererRegistry$Context {
    private final EntityRendererProvider.Context context;

    public EntityRendererRegistry$Context(EntityRendererProvider.Context context) {
        this.context = context;
    }

    public TextureManager getTextureManager() {
        return context.getEntityRenderDispatcher().textureManager;
    }

    public ReloadableResourceManager getResourceManager() {
        return (ReloadableResourceManager) context.getResourceManager();
    }

    public ItemRenderer getItemRenderer() {
        return context.getItemRenderer();
    }
}
