package mmt.standin.com.mojang.math;

/**
 * 1.19.3's Transformation constructors and getters in JOML on 1.19.2's com.mojang.math ones.
 *
 * Read from both releases: the same class, constructors and getters but the math types. JOML values become 1.19.2's
 * with the same components and back (a matrix's entries renamed: JOML column then row, 1.19.2 row then column).
 *
 * Not exact: 1.19.3's getters give the transformation's own objects, these give copies, so a mod that changes one in
 * place changes only the copy.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Transformation {

    private Transformation() {}

    public static com.mojang.math.Transformation init(org.joml.Matrix4f matrix) {
        return new com.mojang.math.Transformation(matrix == null ? null : old(matrix));
    }

    public static com.mojang.math.Transformation init(org.joml.Vector3f translation, org.joml.Quaternionf left, org.joml.Vector3f scale, org.joml.Quaternionf right) {
        return new com.mojang.math.Transformation(
            translation == null ? null : new com.mojang.math.Vector3f(translation.x(), translation.y(), translation.z()),
            left == null ? null : new com.mojang.math.Quaternion(left.x(), left.y(), left.z(), left.w()),
            scale == null ? null : new com.mojang.math.Vector3f(scale.x(), scale.y(), scale.z()),
            right == null ? null : new com.mojang.math.Quaternion(right.x(), right.y(), right.z(), right.w()));
    }

    public static org.joml.Matrix4f getMatrix(com.mojang.math.Transformation self) {
        return joml(self.getMatrix());
    }

    public static org.joml.Vector3f getTranslation(com.mojang.math.Transformation self) {
        com.mojang.math.Vector3f v = self.getTranslation();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }

    public static org.joml.Vector3f getScale(com.mojang.math.Transformation self) {
        com.mojang.math.Vector3f v = self.getScale();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }

    public static org.joml.Quaternionf getLeftRotation(com.mojang.math.Transformation self) {
        com.mojang.math.Quaternion q = self.getLeftRotation();
        return new org.joml.Quaternionf(q.i(), q.j(), q.k(), q.r());
    }

    public static org.joml.Quaternionf getRightRotation(com.mojang.math.Transformation self) {
        com.mojang.math.Quaternion q = self.getRightRotation();
        return new org.joml.Quaternionf(q.i(), q.j(), q.k(), q.r());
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

    private static org.joml.Matrix4f joml(com.mojang.math.Matrix4f m) {
        return new org.joml.Matrix4f(
            m.m00, m.m10, m.m20, m.m30,
            m.m01, m.m11, m.m21, m.m31,
            m.m02, m.m12, m.m22, m.m32,
            m.m03, m.m13, m.m23, m.m33);
    }
}
