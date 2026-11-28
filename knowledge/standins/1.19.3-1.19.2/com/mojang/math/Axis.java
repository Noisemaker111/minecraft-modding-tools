package mmt.standin.com.mojang.math;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 1.19.3's Axis on 1.19.2: the class itself, which 1.19.2 does not have (its axes are the Vector3f constants XP, YP ...,
 * whose rotation gives a com.mojang.math.Quaternion).
 *
 * Read from both releases: 1.19.3 added Axis with the JOML math, a rotation by an angle about each axis as a JOML
 * Quaternionf. Its code here is 1.19.3's as it reads; it uses only JOML, which the port carries on 1.19.2.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math."
 */
@FunctionalInterface
public interface Axis {

    Axis XN = angle -> new Quaternionf().rotationX(-angle);
    Axis XP = angle -> new Quaternionf().rotationX(angle);
    Axis YN = angle -> new Quaternionf().rotationY(-angle);
    Axis YP = angle -> new Quaternionf().rotationY(angle);
    Axis ZN = angle -> new Quaternionf().rotationZ(-angle);
    Axis ZP = angle -> new Quaternionf().rotationZ(angle);

    static Axis of(Vector3f axis) {
        return angle -> new Quaternionf().rotationAxis(angle, axis);
    }

    Quaternionf rotation(float angle);

    default Quaternionf rotationDegrees(float degrees) {
        return rotation(degrees * (float) (Math.PI / 180.0));
    }
}
