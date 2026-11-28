package mmt.standin.net.minecraft.core;

/**
 * 1.19.3's Direction.getRotation(), step() and rotate(Matrix4f, Direction) in JOML on 1.19.2's com.mojang.math ones.
 *
 * Read from both releases: the same three methods but the type; getRotation() and step() give a JOML value with the
 * same components as 1.19.2's (a new one each call in both), and rotate's JOML matrix becomes 1.19.2's with the same
 * entries (JOML names its fields column then row, 1.19.2 row then column).
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Direction {

    private Direction() {}

    public static org.joml.Quaternionf getRotation(net.minecraft.core.Direction self) {
        com.mojang.math.Quaternion q = self.getRotation();
        return new org.joml.Quaternionf(q.i(), q.j(), q.k(), q.r());
    }

    public static org.joml.Vector3f step(net.minecraft.core.Direction self) {
        com.mojang.math.Vector3f v = self.step();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }

    public static net.minecraft.core.Direction rotate(org.joml.Matrix4f matrix, net.minecraft.core.Direction direction) {
        return net.minecraft.core.Direction.rotate(old(matrix), direction);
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
