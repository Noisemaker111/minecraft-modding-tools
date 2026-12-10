package mmt.standin.net.minecraft.client.renderer.texture;

import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;

/**
 * 26.2's INTENTIONAL_MISSING_TEXTURE bypassed the warning on an absent texture to get the checkerboard.
 * Both releases' TextureManager registers that checkerboard at MissingTextureAtlasSprite.getLocation();
 * using the registered texture keeps intentional requests from loading an absent resource in 26.3.
 * The NeoForge 26.3 primer lists the removal of INTENTIONAL_MISSING_TEXTURE.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class TextureManager {

    private TextureManager() {}

    public static Identifier INTENTIONAL_MISSING_TEXTURE() {
        return MissingTextureAtlasSprite.getLocation();
    }
}
