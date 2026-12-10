package mmt.standin.net.minecraft.client.renderer.item;

import java.util.List;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Both releases compute extents as the unique vertex positions of the quads. 1.21.10's array contained mutable
 * vectors decoded from the quad data. 1.21.11 returns read-only vectors shared with the model, so copy them.
 */
public final class BlockModelWrapper {

    private BlockModelWrapper() {}

    public static Vector3f[] computeExtents(List quads) {
        Vector3fc[] positions = net.minecraft.client.renderer.item.BlockModelWrapper.computeExtents(quads);
        Vector3f[] extents = new Vector3f[positions.length];
        for (int i = 0; i < positions.length; i++) {
            extents[i] = new Vector3f(positions[i]);
        }
        return extents;
    }
}
