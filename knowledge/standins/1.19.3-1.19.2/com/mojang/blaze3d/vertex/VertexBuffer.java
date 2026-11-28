package mmt.standin.com.mojang.blaze3d.vertex;

import net.minecraft.client.renderer.ShaderInstance;

/**
 * 1.19.3's VertexBuffer.drawWithShader(Matrix4f, Matrix4f, ShaderInstance) in JOML on 1.19.2's.
 *
 * Read from both releases: the same method, its model-view and projection matrices org.joml.Matrix4f in 1.19.3 and
 * com.mojang.math.Matrix4f in 1.19.2 (fields named row then column, JOML's column then row). Each becomes 1.19.2's
 * with the same entries and 1.19.2's method draws.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
public final class VertexBuffer {

    private VertexBuffer() {}

    public static void drawWithShader(com.mojang.blaze3d.vertex.VertexBuffer self, org.joml.Matrix4f modelView, org.joml.Matrix4f projection, ShaderInstance shader) {
        self.drawWithShader(old(modelView), old(projection), shader);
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
