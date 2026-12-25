package mmt.standin.net.minecraft.client.renderer.texture;

import java.io.IOException;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;

/** 26.3's SimpleTexture on 26.4: the image at its own id in the resource packs. */
public class SimpleTexture extends ReloadableTexture {

    public SimpleTexture(Identifier location) {
        super(location);
    }

    @Override
    public TextureContents loadContents(ResourceManager resources) throws IOException {
        return TextureContents.load(resources, resourceId());
    }
}
