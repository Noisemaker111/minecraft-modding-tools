package mmt.standin.com.mojang.blaze3d.vertex;

import org.joml.Matrix4f;

/**
 * 1.20.4's PoseStack.mulPoseMatrix(matrix) on 1.20.5.
 *
 * Read from both releases: 1.20.4's mulPoseMatrix multiplied the top pose's matrix by the one given. 1.20.5 renamed it
 * mulPose(Matrix4f), which multiplies the same matrix and then also brings the top pose's normal matrix along unless
 * the matrix only translates; the pose matrix is the same, and the normals now follow it as they should.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`com.mojang.blaze3d.vertex.PoseStack#mulPoseMatrix` -> `#mulPose`".
 */
public final class PoseStack {

    private PoseStack() {}

    public static void mulPoseMatrix(com.mojang.blaze3d.vertex.PoseStack self, Matrix4f matrix) {
        self.mulPose(matrix);
    }
}
