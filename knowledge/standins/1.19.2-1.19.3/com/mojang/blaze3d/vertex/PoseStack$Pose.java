package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.PoseStack.Pose;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * 1.19.2's pose constructor on 1.19.3. Both game constructors retain the two matrices by reference; they now
 * take JOML matrices. The access widener that lets a mod construct a pose must open the new constructor.
 * Fabric's 1.19.3 update notes document the rendering math move to JOML (https://fabricmc.net/2022/11/24/1193.html).
 */
public final class PoseStack$Pose {

    private PoseStack$Pose() {}

    public static Pose init(Matrix4f pose, Matrix3f normal) {
        return new Pose(pose, normal);
    }
}
