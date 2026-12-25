package mmt.standin.net.minecraft.client.renderer.texture;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 26.3's TextureManager members that took and gave texture objects, on 26.4.
 *
 * Read from both releases: 26.3's register put the object in the manager's map, closing the one it replaced;
 * registerAndLoad read its image first; getTexture loaded a SimpleTexture for an id nothing held. 26.4's manager keeps a
 * provider per id: it prepares state off the render thread on a reload, releases the old handle and creates the new one,
 * and releases it when the id is released or replaced. What the game registered itself stays the game's: getTexture shows
 * it through a texture object that neither closes nor replaces it.
 */
public final class TextureManager {

    private TextureManager() {}

    private static final Map<Identifier, Held> HELD = new ConcurrentHashMap<>();

    /** Provides one texture object under its id. */
    static final class Held implements TextureProvider {

        final Identifier id;
        final AbstractTexture texture;
        private boolean loading;

        Held(Identifier id, AbstractTexture texture) {
            this.id = id;
            this.texture = texture;
        }

        // The interface is compiled against without its throws clause: an unreadable image goes on as unchecked.
        @Override
        public TextureContents prepareState(ResourceManager resources, Identifier location) {
            loading = true;
            if (!(texture instanceof ReloadableTexture reloadable)) {
                return TextureContents.createMissing();
            }
            try {
                return reloadable.loadContents(resources);
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
        }

        @Override
        public TextureContents missingState() {
            loading = true;
            return TextureContents.createMissing();
        }

        @Override
        public TextureHandle createTexture(TextureProvider.IntermediaryResources state, Identifier location) {
            loading = false;
            if (texture instanceof ReloadableTexture reloadable) {
                reloadable.apply((TextureContents) state);
            } else if (texture instanceof DynamicTexture dynamic && dynamic.texture == null) {
                dynamic.create();
                dynamic.upload();
            }
            return texture;
        }

        @Override
        public void dumpContents(Identifier location, Path folder, TextureHandle handle) {}

        @Override
        public void releaseTexture(TextureHandle handle) {
            if (!loading) {
                HELD.remove(id, this);
                texture.close();
            } else if (texture instanceof ReloadableTexture || texture instanceof DynamicTexture) {
                // A reload makes these again (createTexture); one a mod filled itself is kept as it is.
                texture.releaseTextures();
            }
        }
    }

    public static void register(net.minecraft.client.renderer.texture.TextureManager self, Identifier id, AbstractTexture texture) {
        Held held = HELD.get(id);
        if (held == null || held.texture != texture) {
            held = new Held(id, texture);
            HELD.put(id, held);
            self.registerProvider(id, held);
        }
        self.getTexture(id);
    }

    public static void registerAndLoad(net.minecraft.client.renderer.texture.TextureManager self, Identifier id, ReloadableTexture texture) {
        register(self, id, texture);
    }

    public static void registerForNextReload(net.minecraft.client.renderer.texture.TextureManager self, Identifier location) {
        Held held = new Held(location, new SimpleTexture(location));
        HELD.put(location, held);
        self.registerProvider(location, held);
    }

    public static AbstractTexture getTexture(net.minecraft.client.renderer.texture.TextureManager self, Identifier id) {
        Held held = HELD.get(id);
        return held != null ? held.texture : new Borrowed(self.getTexture(id));
    }

    /** A texture the game itself holds under an id (an atlas, an image of a resource pack), seen as 26.3's object. */
    static final class Borrowed extends AbstractTexture {

        private final TextureHandle handle;

        Borrowed(TextureHandle handle) {
            this.handle = handle;
        }

        @Override
        public GpuTextureView getTextureView() {
            return handle.textureView();
        }

        @Override
        public GpuTexture getTexture() {
            return handle.textureView().texture();
        }

        @Override
        public GpuSampler getSampler() {
            return handle.sampler();
        }

        @Override
        public void close() {}

        @Override
        protected void releaseTextures() {}
    }
}
