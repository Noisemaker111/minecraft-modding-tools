package mmt.standin.com.mojang.blaze3d.systems;

/**
 * 1.19.3's RenderSystem projection, texture and model-view matrices in JOML on 1.19.2's com.mojang.math ones.
 *
 * Read from both releases: 1.19.3's setProjectionMatrix(Matrix4f), setTextureMatrix(Matrix4f), getProjectionMatrix()
 * and getModelViewMatrix() take and give org.joml.Matrix4f; 1.19.2's the same with com.mojang.math.Matrix4f (fields named row then column, JOML's
 * column then row). Set: the JOML matrix becomes 1.19.2's with the same entries. Get: a JOML copy of 1.19.2's.
 *
 * Not exact: the matrices a getter gives are copies; 1.19.3 gives the matrix RenderSystem holds, so a mod that changes
 * it in place changes only the copy here.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
public final class RenderSystem {

    private RenderSystem() {}

    public static void setProjectionMatrix(org.joml.Matrix4f m) {
        com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(old(m));
    }

    public static void setTextureMatrix(org.joml.Matrix4f m) {
        com.mojang.blaze3d.systems.RenderSystem.setTextureMatrix(old(m));
    }

    public static org.joml.Matrix4f getProjectionMatrix() {
        return joml(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix());
    }

    public static org.joml.Matrix4f getModelViewMatrix() {
        return joml(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix());
    }

    private static org.joml.Matrix4f joml(com.mojang.math.Matrix4f m) {
        return new org.joml.Matrix4f(
            m.m00, m.m10, m.m20, m.m30,
            m.m01, m.m11, m.m21, m.m31,
            m.m02, m.m12, m.m22, m.m32,
            m.m03, m.m13, m.m23, m.m33);
    }

    private static com.mojang.math.Matrix4f old(org.joml.Matrix4f m) {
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
        return old;
    }
}
