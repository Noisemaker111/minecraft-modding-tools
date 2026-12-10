package mmt.standin.net.minecraft.client.renderer.block.model;

import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;

/**
 * 1.21.1's BakedQuad 5-arg constructor on 1.21.2, written as an extendable subclass so mod subclasses keep super(...).
 *
 * Read from both releases: 1.21.1 constructed BakedQuad(vertices, tintIndex, direction, sprite, shade). 1.21.2 added a
 * trailing int lightEmission parameter (defaulting to 0 in FaceBakery when not emissive).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BakedQuad constructor now takes int lightEmission.
 */
public class BakedQuad extends net.minecraft.client.renderer.block.model.BakedQuad {

    public BakedQuad(int[] vertices, int tintIndex, Direction direction, TextureAtlasSprite sprite, boolean shade) {
        super(vertices, tintIndex, direction, sprite, shade, 0);
    }

    public BakedQuad(int[] vertices, int tintIndex, Direction direction, TextureAtlasSprite sprite, boolean shade, int lightEmission) {
        super(vertices, tintIndex, direction, sprite, shade, lightEmission);
    }

    public static net.minecraft.client.renderer.block.model.BakedQuad init(int[] vertices, int tintIndex, Direction direction, TextureAtlasSprite sprite, boolean shade) {
        return new BakedQuad(vertices, tintIndex, direction, sprite, shade);
    }
}
