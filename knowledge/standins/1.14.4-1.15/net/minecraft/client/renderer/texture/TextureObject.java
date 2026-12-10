package mmt.standin.net.minecraft.client.renderer.texture;

import java.io.IOException;
import java.util.concurrent.Executor;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * 1.14.4's texture interface on 1.15's texture base class.
 *
 * 1.14.4's AbstractTexture implemented TextureObject. In 1.15 it declares load, getId, bind and reset itself.
 * TextureManager registers and returns AbstractTexture directly, retaining the boolean registration result and the
 * missing-texture fallback. The former pushFilter and popFilter pair needs the removed saved-filter state.
 *
 * Fabric's 1.15 update notes (https://fabricmc.net/2019/12/10/115.html) cover the renderer overhaul. The texture
 * interface change and the registration contract come from the two game jars.
 */
public final class TextureObject {

    private TextureObject() {}

    public static void load(AbstractTexture self, ResourceManager resources) throws IOException {
        self.load(resources);
    }

    public static int getId(AbstractTexture self) {
        return self.getId();
    }

    public static void bind(AbstractTexture self) {
        self.bind();
    }

    public static void reset(AbstractTexture self, TextureManager textures, ResourceManager resources,
                             ResourceLocation id, Executor executor) {
        self.reset(textures, resources, id, executor);
    }
}
