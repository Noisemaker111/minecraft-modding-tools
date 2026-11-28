package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.math.Quaternion;
import org.joml.Quaternionf;

/**
 * 1.19.3's EntityRenderDispatcher.overrideCameraOrientation(Quaternionf) on 1.19.2's, which takes a
 * com.mojang.math.Quaternion.
 *
 * Read from both releases: the same method, which keeps the rotation name tags and other billboards face; 1.19.2's
 * takes the same four components in its own type.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
public final class EntityRenderDispatcher {

    private EntityRenderDispatcher() {}

    public static void overrideCameraOrientation(net.minecraft.client.renderer.entity.EntityRenderDispatcher self, Quaternionf q) {
        self.overrideCameraOrientation(new Quaternion(q.x(), q.y(), q.z(), q.w()));
    }
}
