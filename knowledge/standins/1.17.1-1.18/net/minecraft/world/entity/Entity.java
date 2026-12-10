package mmt.standin.net.minecraft.world.entity;

import com.google.common.collect.FluentIterable;
import java.util.Iterator;
import java.util.stream.Stream;
import mmt.standin.net.minecraft.util.RewindableStream;
import mmt.standin.net.minecraft.world.level.CollisionGetter;
import net.minecraft.core.AxisCycle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.17.1's Entity chose a block scan for motion along one axis and a swept box for motion along several.
 * The 1.18 game always collects collision shapes up front. Keep the old axis order and the explicit
 * CollisionContext used by the one-axis block scan. The 1.18 Shapes.collide accepts the same shapes as an Iterable.
 */
@SuppressWarnings("unchecked")
public final class Entity {

    private static final double EPSILON = 1.0E-7;

    private Entity() {}

    public static Vec3 collideBoundingBoxHeuristically(net.minecraft.world.entity.Entity entity, Vec3 motion, AABB box,
                                                       Level level, CollisionContext context, FluentIterable extraShapes) {
        if (motion.x == 0 && motion.y == 0) {
            double z = motion.z == 0 ? motion.z : collideAxis(Axis.Z, box, level, motion.z, context, extraShapes);
            return new Vec3(motion.x, motion.y, z);
        }
        if (motion.x == 0 && motion.z == 0) {
            return new Vec3(motion.x, collideAxis(Axis.Y, box, level, motion.y, context, extraShapes), motion.z);
        }
        if (motion.y == 0 && motion.z == 0) {
            return new Vec3(collideAxis(Axis.X, box, level, motion.x, context, extraShapes), motion.y, motion.z);
        }
        Stream<VoxelShape> blocks = CollisionGetter.getBlockCollisions(level, entity, box.expandTowards(motion));
        return collideBoundingBoxLegacy(motion, box, RewindableStream.init(Stream.concat(RewindableStream.getStream(extraShapes), blocks)));
    }

    public static Vec3 collideBoundingBoxLegacy(Vec3 motion, AABB box, FluentIterable shapes) {
        double x = motion.x;
        double y = motion.y;
        double z = motion.z;
        if (y != 0) {
            y = Shapes.collide(Axis.Y, box, shapes, y);
            box = box.move(0, y, 0);
        }
        boolean zFirst = Math.abs(x) < Math.abs(z);
        if (zFirst && z != 0) {
            z = Shapes.collide(Axis.Z, box, shapes, z);
            box = box.move(0, 0, z);
        }
        if (x != 0) {
            x = Shapes.collide(Axis.X, box, shapes, x);
            box = box.move(x, 0, 0);
        }
        if (!zFirst && z != 0) {
            z = Shapes.collide(Axis.Z, box, shapes, z);
        }
        return new Vec3(x, y, z);
    }

    private static double collideAxis(Axis axis, AABB box, LevelReader level, double distance,
                                      CollisionContext context, FluentIterable extraShapes) {
        if (box.getXsize() < 1.0E-6 || box.getYsize() < 1.0E-6 || box.getZsize() < 1.0E-6) {
            return distance;
        }
        if (Math.abs(distance) < EPSILON) {
            return 0;
        }

        // Scan in increasing distance along the moving axis and narrow the scan as shapes shorten the motion.
        AxisCycle cycle = AxisCycle.between(Axis.Z, axis);
        Axis firstPerpendicular = cycle.cycle(Axis.X);
        Axis secondPerpendicular = cycle.cycle(Axis.Y);
        int minX = Mth.floor(box.min(firstPerpendicular) - EPSILON) - 1;
        int maxX = Mth.floor(box.max(firstPerpendicular) + EPSILON) + 1;
        int minY = Mth.floor(box.min(secondPerpendicular) - EPSILON) - 1;
        int maxY = Mth.floor(box.max(secondPerpendicular) + EPSILON) + 1;
        double minZ = box.min(axis) - EPSILON;
        double maxZ = box.max(axis) + EPSILON;
        int step = distance > 0 ? 1 : -1;
        int start = distance > 0 ? Mth.floor(box.max(axis) - EPSILON) - 1 : Mth.floor(box.min(axis) + EPSILON) + 1;
        int end = endOfScan(distance, minZ, maxZ);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int z = start; step > 0 ? z <= end : z >= end; z += step) {
            for (int x = minX; x <= maxX; x++) {
                for (int y = minY; y <= maxY; y++) {
                    int edges = (x == minX || x == maxX ? 1 : 0)
                        + (y == minY || y == maxY ? 1 : 0)
                        + (z == start || z == end ? 1 : 0);
                    if (edges == 3) {
                        continue;
                    }
                    pos.set(cycle, x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if ((edges == 1 && !state.hasLargeCollisionShape()) || (edges == 2 && !state.is(Blocks.MOVING_PISTON))) {
                        continue;
                    }
                    VoxelShape shape = state.getCollisionShape(level, pos, context);
                    distance = shape.collide(axis, box.move(-pos.getX(), -pos.getY(), -pos.getZ()), distance);
                    if (Math.abs(distance) < EPSILON) {
                        return 0;
                    }
                    end = endOfScan(distance, minZ, maxZ);
                }
            }
        }
        Iterator<VoxelShape> shapes = extraShapes.iterator();
        while (shapes.hasNext()) {
            distance = shapes.next().collide(axis, box, distance);
        }
        return distance;
    }

    private static int endOfScan(double distance, double min, double max) {
        return distance > 0 ? Mth.floor(max + distance) + 1 : Mth.floor(min + distance) - 1;
    }
}
