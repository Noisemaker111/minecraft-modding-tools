package mmt.standin.net.minecraft.world.entity;

/**
 * In 1.19.3, LivingEntity.calculateEntityAnimation updated animationSpeedOld, animationSpeed and animationPosition
 * on the entity. In 1.19.4 the same three values live in WalkAnimationState and its update method. Keep direct legacy
 * reads and writes on that state, including the previous speed used when interpolating between ticks.
 */
public final class LivingEntity {

    private LivingEntity() {}

    public static float animationSpeedOld(net.minecraft.world.entity.LivingEntity self) {
        return self.walkAnimation.speedOld;
    }

    public static void animationSpeedOld(net.minecraft.world.entity.LivingEntity self, float speed) {
        self.walkAnimation.speedOld = speed;
    }

    public static float animationSpeed(net.minecraft.world.entity.LivingEntity self) {
        return self.walkAnimation.speed();
    }

    public static void animationSpeed(net.minecraft.world.entity.LivingEntity self, float speed) {
        self.walkAnimation.setSpeed(speed);
    }

    public static float animationPosition(net.minecraft.world.entity.LivingEntity self) {
        return self.walkAnimation.position();
    }

    public static void animationPosition(net.minecraft.world.entity.LivingEntity self, float position) {
        self.walkAnimation.position = position;
    }
}
