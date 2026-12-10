package mmt.standin.net.minecraft.client.renderer.block.model;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;

/**
 * The 1.21.11 BakedQuad stores the sprite, tint index, shade and light emission on the quad.
 * The 26.1 quad stores those same values together in its material info.
 */
public final class BakedQuad {

    private BakedQuad() {}

    public static TextureAtlasSprite sprite(net.minecraft.client.resources.model.geometry.BakedQuad self) {
        return self.materialInfo().sprite();
    }

    public static int tintIndex(net.minecraft.client.resources.model.geometry.BakedQuad self) {
        return self.materialInfo().tintIndex();
    }

    public static boolean isTinted(net.minecraft.client.resources.model.geometry.BakedQuad self) {
        return self.materialInfo().isTinted();
    }

    public static boolean shade(net.minecraft.client.resources.model.geometry.BakedQuad self) {
        return self.materialInfo().shade();
    }

    public static int lightEmission(net.minecraft.client.resources.model.geometry.BakedQuad self) {
        return self.materialInfo().lightEmission();
    }
}
