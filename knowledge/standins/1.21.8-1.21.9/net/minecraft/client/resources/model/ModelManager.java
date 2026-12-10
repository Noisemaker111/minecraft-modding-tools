package mmt.standin.net.minecraft.client.resources.model;

import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.8's ModelManager.getAtlas looked up an atlas by its texture location in AtlasSet.
 * In 1.21.9 Minecraft owns AtlasManager. Its getAtlasOrThrow takes the atlas definition ID,
 * so match the texture location on the atlases it exposes instead.
 * NeoForge's 1.21.9 primer describes ModelManager's atlas handling moving to AtlasManager.
 */
public final class ModelManager {

    private ModelManager() {}

    public static TextureAtlas getAtlas(net.minecraft.client.resources.model.ModelManager self, ResourceLocation texture) {
        Objects.requireNonNull(self);
        TextureAtlas[] match = new TextureAtlas[1];
        Minecraft.getInstance().getAtlasManager().forEach((id, atlas) -> {
            if (((TextureAtlas) atlas).location().equals(texture)) {
                match[0] = (TextureAtlas) atlas;
            }
        });
        return Objects.requireNonNull(match[0]);
    }
}
