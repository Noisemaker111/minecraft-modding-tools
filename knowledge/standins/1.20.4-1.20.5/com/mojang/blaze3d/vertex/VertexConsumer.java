package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.block.model.BakedQuad;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * 1.20.4's VertexConsumer.normal(matrix, x, y, z) and its two putBulkData forms without an alpha on 1.20.5.
 *
 * Read from both releases: 1.20.4's normal(matrix, x, y, z) transformed (x, y, z) by the matrix and gave the result to
 * normal(x, y, z); 1.20.5 takes the pose in its place and keeps normal(x, y, z), so the old steps still are the same
 * normal. 1.20.4's putBulkData(pose, quad, red, green, blue, light, overlay) and putBulkData(pose, quad, brightness,
 * red, green, blue, lights, overlay, readAlpha) wrote every vertex with alpha 1.0 (readAlpha only read the quad's own
 * red, green and blue); 1.20.5's take the alpha after blue and pass it where 1.20.4 passed 1.0. Alpha 1.0 draws the
 * same quads.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`com.mojang.blaze3d.vertex.VertexConsumer#putBulkData` now takes in the alpha parameter for the color"; it does not list normal(matrix, ...), which is from the game's code alone.
 */
public final class VertexConsumer {

    private VertexConsumer() {}

    public static com.mojang.blaze3d.vertex.VertexConsumer normal(com.mojang.blaze3d.vertex.VertexConsumer self, Matrix3f matrix, float x, float y, float z) {
        Vector3f normal = matrix.transform(new Vector3f(x, y, z));
        return self.normal(normal.x(), normal.y(), normal.z());
    }

    public static void putBulkData(com.mojang.blaze3d.vertex.VertexConsumer self, PoseStack.Pose pose, BakedQuad quad, float red, float green, float blue, int light, int overlay) {
        self.putBulkData(pose, quad, red, green, blue, 1.0F, light, overlay);
    }

    public static void putBulkData(com.mojang.blaze3d.vertex.VertexConsumer self, PoseStack.Pose pose, BakedQuad quad, float[] brightness, float red, float green, float blue, int[] lights, int overlay, boolean readAlpha) {
        self.putBulkData(pose, quad, brightness, red, green, blue, 1.0F, lights, overlay, readAlpha);
    }
}
