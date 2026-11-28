package mmt.standin.com.mojang.blaze3d.vertex;

/**
 * 1.20.5's PoseStack.Pose.transformNormal on 1.20.4, for a port back.
 *
 * Read from both releases' decompiled game: 1.20.5's transformNormal(x, y, z, out) is normal.transform(x, y, z, out),
 * normalized unless the pose's normals are trusted, and the Vector3f form passes the vector's parts. A pose's normals
 * stop being trusted on a scale that is not the same on every axis (PoseStack.scale); 1.20.4 has no such flag and its
 * PoseStack.scale scales the normal matrix the same way (by the cube root over each axis), so its normals are unit length
 * exactly where 1.20.5's are trusted. The transformed normal is normalized where it is not unit length, which gives
 * 1.20.5's result in both cases (a zero vector is left as it is).
 */
public final class PoseStack$Pose {

    private PoseStack$Pose() {}

    public static org.joml.Vector3f transformNormal(com.mojang.blaze3d.vertex.PoseStack.Pose self, float x, float y, float z, org.joml.Vector3f out) {
        org.joml.Vector3f made = self.normal().transform(x, y, z, out);
        float length = made.lengthSquared();
        return length > 0.0F && Math.abs(length - 1.0F) > 1.0E-5F ? made.normalize() : made;
    }

    public static org.joml.Vector3f transformNormal(com.mojang.blaze3d.vertex.PoseStack.Pose self, org.joml.Vector3f normal, org.joml.Vector3f out) {
        return transformNormal(self, normal.x, normal.y, normal.z, out);
    }
}
