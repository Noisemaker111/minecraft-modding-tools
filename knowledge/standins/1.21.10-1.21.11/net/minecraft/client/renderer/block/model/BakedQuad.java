package mmt.standin.net.minecraft.client.renderer.block.model;

import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * 1.21.10 FaceBakery.fillVertex wrote four eight-int vertices with XYZ, white, UV, and two unused slots. In 1.21.11
 * FaceBakery.bakeVertex writes positions and packed UVs into the quad. Rebuild the legacy layout for readers and
 * decode that layout for constructors. The returned array is a snapshot of the new quad.
 */
public final class BakedQuad {

    private static final int STRIDE = 8;
    private static final int UV_OFFSET = 4;

    private BakedQuad() {}

    public static net.minecraft.client.renderer.block.model.BakedQuad init(int[] vertices, int tintIndex, Direction face,
                                                                          TextureAtlasSprite sprite, boolean shade, int lightEmission) {
        return new net.minecraft.client.renderer.block.model.BakedQuad(
            position(vertices, 0), position(vertices, 1), position(vertices, 2), position(vertices, 3),
            uv(vertices, 0), uv(vertices, 1), uv(vertices, 2), uv(vertices, 3),
            tintIndex, face, sprite, shade, lightEmission
        );
    }

    public static int[] vertices(net.minecraft.client.renderer.block.model.BakedQuad self) {
        int[] vertices = new int[net.minecraft.client.renderer.block.model.BakedQuad.VERTEX_COUNT * STRIDE];
        for (int i = 0; i < net.minecraft.client.renderer.block.model.BakedQuad.VERTEX_COUNT; i++) {
            int offset = i * STRIDE;
            Vector3fc position = self.position(i);
            long uv = self.packedUV(i);
            vertices[offset] = Float.floatToRawIntBits(position.x());
            vertices[offset + 1] = Float.floatToRawIntBits(position.y());
            vertices[offset + 2] = Float.floatToRawIntBits(position.z());
            vertices[offset + 3] = 0xffffffff;
            vertices[offset + UV_OFFSET] = Float.floatToRawIntBits(UVPair.unpackU(uv));
            vertices[offset + UV_OFFSET + 1] = Float.floatToRawIntBits(UVPair.unpackV(uv));
        }
        return vertices;
    }

    private static Vector3fc position(int[] vertices, int index) {
        int offset = index * STRIDE;
        return new Vector3f(
            Float.intBitsToFloat(vertices[offset]),
            Float.intBitsToFloat(vertices[offset + 1]),
            Float.intBitsToFloat(vertices[offset + 2])
        );
    }

    private static long uv(int[] vertices, int index) {
        int offset = index * STRIDE + UV_OFFSET;
        return UVPair.pack(Float.intBitsToFloat(vertices[offset]), Float.intBitsToFloat(vertices[offset + 1]));
    }
}
