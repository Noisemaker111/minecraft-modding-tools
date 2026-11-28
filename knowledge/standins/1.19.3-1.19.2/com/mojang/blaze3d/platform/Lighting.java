package mmt.standin.com.mojang.blaze3d.platform;

/**
 * 1.19.3's Lighting.setupLevel and setupNetherLevel, which take a JOML Matrix4f, on 1.19.2's, which take a
 * com.mojang.math.Matrix4f.
 *
 * Read from both releases: the same two methods but the matrix's type. The JOML matrix becomes 1.19.2's with the same
 * entries (JOML names its fields column then row, 1.19.2 row then column) and 1.19.2's method sets the lights.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Lighting {

    private Lighting() {}

    public static void setupLevel(org.joml.Matrix4f matrix) {
        com.mojang.blaze3d.platform.Lighting.setupLevel(old(matrix));
    }

    public static void setupNetherLevel(org.joml.Matrix4f matrix) {
        com.mojang.blaze3d.platform.Lighting.setupNetherLevel(old(matrix));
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
