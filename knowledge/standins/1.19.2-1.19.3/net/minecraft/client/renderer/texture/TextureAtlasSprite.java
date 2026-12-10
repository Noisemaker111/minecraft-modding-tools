package mmt.standin.net.minecraft.client.renderer.texture;

import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

/**
 * Sprite data accessors from 1.19.2 on 1.19.3. The older sprite held the name, dimensions, pixels and animation
 * frames itself. The newer one delegates that data to its SpriteContents, as its upload and UV calculations do.
 * It also keeps the atlas location instead of the atlas object. ModelManager registers the loaded atlas at that
 * location in the texture manager, where the old accessor can find it.
 * See the texture atlas changes in Fabric's 1.19.3 update notes (https://fabricmc.net/2022/11/24/1193.html).
 */
public final class TextureAtlasSprite {

    private TextureAtlasSprite() {}

    public static TextureAtlas atlas(net.minecraft.client.renderer.texture.TextureAtlasSprite self) {
        return (TextureAtlas) Minecraft.getInstance().getTextureManager().getTexture(self.atlasLocation(), null);
    }

    public static int getWidth(net.minecraft.client.renderer.texture.TextureAtlasSprite self) {
        return self.contents().width();
    }

    public static int getHeight(net.minecraft.client.renderer.texture.TextureAtlasSprite self) {
        return self.contents().height();
    }

    public static ResourceLocation getName(net.minecraft.client.renderer.texture.TextureAtlasSprite self) {
        return self.contents().name();
    }

    public static IntStream getUniqueFrames(net.minecraft.client.renderer.texture.TextureAtlasSprite self) {
        return self.contents().getUniqueFrames();
    }

    public static boolean isTransparent(net.minecraft.client.renderer.texture.TextureAtlasSprite self, int frame, int x, int y) {
        return self.contents().isTransparent(frame, x, y);
    }
}
