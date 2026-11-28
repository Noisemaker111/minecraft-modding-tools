package mmt.standin.net.minecraft.client;

/**
 * 1.19.3's Camera.rotation(), getLookVector(), getUpVector() and getLeftVector(), which give JOML values, on 1.19.2's,
 * which give com.mojang.math ones.
 *
 * Read from both releases: the same four methods but the type; each gives a JOML value with the same components.
 *
 * Not exact: 1.19.3 gives the camera's own objects, these give copies, so a mod that changes one in place changes only
 * the copy.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Camera {

    private Camera() {}

    public static org.joml.Quaternionf rotation(net.minecraft.client.Camera self) {
        com.mojang.math.Quaternion q = self.rotation();
        return new org.joml.Quaternionf(q.i(), q.j(), q.k(), q.r());
    }

    public static org.joml.Vector3f getLookVector(net.minecraft.client.Camera self) {
        com.mojang.math.Vector3f v = self.getLookVector();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }

    public static org.joml.Vector3f getUpVector(net.minecraft.client.Camera self) {
        com.mojang.math.Vector3f v = self.getUpVector();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }

    public static org.joml.Vector3f getLeftVector(net.minecraft.client.Camera self) {
        com.mojang.math.Vector3f v = self.getLeftVector();
        return new org.joml.Vector3f(v.x(), v.y(), v.z());
    }
}
