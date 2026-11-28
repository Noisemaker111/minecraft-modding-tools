package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.math.Quaternion;
import org.joml.Quaternionf;

/**
 * 1.19.3's PoseStack.translate(float...), mulPose(Quaternionf) and mulPoseMatrix(org.joml.Matrix4f) on 1.19.2.
 *
 * Read from both releases: 1.19.3's translate(x, y, z) in floats translates the last pose's matrix, as 1.19.2's
 * translate(double...) does after its own cast to float; mulPose(q) rotates the pose and normal matrices by q, as
 * 1.19.2's mulPose(Quaternion) does with the same four components; mulPoseMatrix(m) multiplies the pose matrix by m on
 * the right, as 1.19.2's does with its own matrix type. Here the JOML value becomes 1.19.2's type with the same
 * entries (JOML names column then row, 1.19.2 row then column), then 1.19.2's method runs.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
public final class PoseStack {

    private PoseStack() {}

    public static void translate(com.mojang.blaze3d.vertex.PoseStack self, float x, float y, float z) {
        self.translate(x, y, z);
    }

    public static void mulPose(com.mojang.blaze3d.vertex.PoseStack self, Quaternionf q) {
        self.mulPose(new Quaternion(q.x(), q.y(), q.z(), q.w()));
    }

    public static void mulPoseMatrix(com.mojang.blaze3d.vertex.PoseStack self, org.joml.Matrix4f m) {
        com.mojang.math.Matrix4f old = new com.mojang.math.Matrix4f();
        old.m00 = m.m00();
        old.m01 = m.m10();
        old.m02 = m.m20();
        old.m03 = m.m30();
        old.m10 = m.m01();
        old.m11 = m.m11();
        old.m12 = m.m21();
        old.m13 = m.m31();
        old.m20 = m.m02();
        old.m21 = m.m12();
        old.m22 = m.m22();
        old.m23 = m.m32();
        old.m30 = m.m03();
        old.m31 = m.m13();
        old.m32 = m.m23();
        old.m33 = m.m33();
        self.mulPoseMatrix(old);
    }
}
