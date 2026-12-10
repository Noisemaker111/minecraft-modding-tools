package mmt.standin.net.minecraft.world.level;

import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 1.17.1 used CollisionSpliterator, which considered the entity's world border before scanning blocks.
 * 1.18 serves those block shapes as an Iterable and handles the border separately. Keep the old
 * spliterator's border test and order for callers that consume the stream themselves.
 */
public final class CollisionGetter {

    private static final double EPSILON = 1.0E-7;

    private CollisionGetter() {}

    @SuppressWarnings("unchecked")
    public static Stream<VoxelShape> getBlockCollisions(net.minecraft.world.level.CollisionGetter self, Entity entity, AABB box) {
        Iterable<VoxelShape> blocks = self.getBlockCollisions(entity, box);
        Stream<VoxelShape> shapes = StreamSupport.stream(blocks.spliterator(), false);
        if (entity == null) {
            return shapes;
        }
        return Stream.concat(Stream.of(entity).flatMap(source -> borderCollision(self.getWorldBorder(), source.getBoundingBox())), shapes);
    }

    private static Stream<VoxelShape> borderCollision(WorldBorder border, AABB box) {
        if (box.minX > Mth.floor(border.getMinX()) && box.minZ > Mth.floor(border.getMinZ())
            && box.maxX < Mth.ceil(border.getMaxX()) && box.maxZ < Mth.ceil(border.getMaxZ())) {
            return Stream.empty();
        }
        VoxelShape edge = border.getCollisionShape();
        if (Shapes.joinIsNotEmpty(edge, Shapes.create(box.deflate(EPSILON)), BooleanOp.AND)
            || !Shapes.joinIsNotEmpty(edge, Shapes.create(box.inflate(EPSILON)), BooleanOp.AND)) {
            return Stream.empty();
        }
        return Stream.of(edge);
    }
}
