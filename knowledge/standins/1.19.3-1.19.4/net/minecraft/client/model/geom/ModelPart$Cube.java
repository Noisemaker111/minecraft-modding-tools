package mmt.standin.net.minecraft.client.model.geom;

import java.util.EnumSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;

/**
 * The 1.19.3 ModelPart.Cube constructor built all six faces. The 1.19.4 constructor takes a set of faces and
 * builds the same polygons when all six directions are present, as CubeListBuilder does for its ordinary boxes.
 */
public class ModelPart$Cube extends ModelPart.Cube {

    public ModelPart$Cube(int u, int v, float x, float y, float z, float width, float height, float depth,
            float inflateX, float inflateY, float inflateZ, boolean mirror, float textureWidth, float textureHeight) {
        super(u, v, x, y, z, width, height, depth, inflateX, inflateY, inflateZ, mirror,
                textureWidth, textureHeight, EnumSet.allOf(Direction.class));
    }

    public static ModelPart.Cube init(int u, int v, float x, float y, float z, float width, float height, float depth,
            float inflateX, float inflateY, float inflateZ, boolean mirror, float textureWidth, float textureHeight) {
        return new ModelPart.Cube(u, v, x, y, z, width, height, depth, inflateX, inflateY, inflateZ, mirror,
                textureWidth, textureHeight, EnumSet.allOf(Direction.class));
    }
}
