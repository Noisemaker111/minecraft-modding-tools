package mmt.standin.com.mojang.blaze3d.vertex;

import net.minecraft.util.FastColor;

/**
 * The all-in-one vertex from the 1.20.6 VertexConsumer API takes four float color channels.
 * In 1.21 addVertex takes packed ARGB and still takes position, UV, overlay, light and normal.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) calls out the replacement "vertex -> addVertex".
 */
public final class VertexConsumer {
    private VertexConsumer() {}

    public static void vertex(com.mojang.blaze3d.vertex.VertexConsumer self, float x, float y, float z, float red, float green, float blue, float alpha, float u, float v, int overlay, int light, float nx, float ny, float nz) {
        self.addVertex(x, y, z, FastColor.ARGB32.colorFromFloat(alpha, red, green, blue), u, v, overlay, light, nx, ny, nz);
    }
}
