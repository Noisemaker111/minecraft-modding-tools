package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.PoseStack;

/**
 * 1.19.3's PoseStack.Pose.pose() and normal(), which give JOML matrices, on 1.19.2's, which give com.mojang.math ones.
 *
 * Read from both releases: 1.19.3's Pose holds an org.joml.Matrix4f and Matrix3f and hands back those objects; 1.19.2's
 * holds com.mojang.math.Matrix4f and Matrix3f, fields named row then column (m01 is row 0, column 1), where JOML names
 * column then row. 1.19.2 has no JOML of its own: the port carries 1.19.3's JOML jar in a mod that uses it.
 *
 * Not exact: each call gives a JOML copy of the pose's matrix as it is then, not the pose's own matrix. Reading it
 * (passing it to a vertex, a font, a transform) is 1.19.3's; a mod that changes the returned matrix in place changes
 * only the copy, where 1.19.3 changes the pose.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
public final class PoseStack$Pose {

    private PoseStack$Pose() {}

    public static org.joml.Matrix4f pose(PoseStack.Pose self) {
        com.mojang.math.Matrix4f m = self.pose();
        return new org.joml.Matrix4f(
            m.m00, m.m10, m.m20, m.m30,
            m.m01, m.m11, m.m21, m.m31,
            m.m02, m.m12, m.m22, m.m32,
            m.m03, m.m13, m.m23, m.m33);
    }

    public static org.joml.Matrix3f normal(PoseStack.Pose self) {
        com.mojang.math.Matrix3f m = self.normal();
        return new org.joml.Matrix3f(
            m.m00, m.m10, m.m20,
            m.m01, m.m11, m.m21,
            m.m02, m.m12, m.m22);
    }
}
