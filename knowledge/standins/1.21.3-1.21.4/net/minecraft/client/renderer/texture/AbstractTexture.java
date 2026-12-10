package mmt.standin.net.minecraft.client.renderer.texture;

import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 1.21.3's reset called TextureManager.register, which loaded and registered the texture. 1.21.4
 * splits resource-backed textures (registerAndLoad) from textures that only need to be registered.
 * The split is part of the texture rework in NeoForge's 1.21.4 primer (CC BY 4.0).
 */
public final class AbstractTexture {
    private AbstractTexture() {}

    public static void reset(net.minecraft.client.renderer.texture.AbstractTexture self,
            net.minecraft.client.renderer.texture.TextureManager textures, ResourceManager resources,
            ResourceLocation id, Executor executor) {
        if (self instanceof ReloadableTexture reloadable) {
            textures.registerAndLoad(id, reloadable);
        } else {
            textures.register(id, self);
        }
    }
}
