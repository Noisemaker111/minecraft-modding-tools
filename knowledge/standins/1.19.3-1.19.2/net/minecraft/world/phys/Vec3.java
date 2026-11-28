package mmt.standin.net.minecraft.world.phys;


/**
 * 1.19.3's new Vec3(org.joml.Vector3f) on 1.19.2's new Vec3(com.mojang.math.Vector3f).
 *
 * Read from both releases: both make the vector of the float vector's x, y and z; here with 1.19.2's Vec3(x, y, z).
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Vec3 {

    private Vec3() {}

    public static net.minecraft.world.phys.Vec3 init(org.joml.Vector3f v) {
        return new net.minecraft.world.phys.Vec3(v.x(), v.y(), v.z());
    }
}
