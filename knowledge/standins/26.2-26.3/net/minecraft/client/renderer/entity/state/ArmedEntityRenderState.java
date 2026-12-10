package mmt.standin.net.minecraft.client.renderer.entity.state;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;

/**
 * 26.2's extractArmedEntityRenderState read the opposite of mainArm for OFF_HAND and mainArm otherwise.
 * The NeoForge 26.3 primer says "attackArm, swingAnimationType merged into currentSwing". 26.3's
 * extraction fills currentSwing from LivingEntity and the hand is now on its SwingDescription.
 * https://github.com/neoforged/.github/blob/main/primers/26.3/index.md
 */
public final class ArmedEntityRenderState {

    private ArmedEntityRenderState() {}

    public static HumanoidArm attackArm(net.minecraft.client.renderer.entity.state.ArmedEntityRenderState self) {
        LivingEntity.SwingDescription swing = self.currentSwing;
        return swing != null && swing.hand() == InteractionHand.OFF_HAND ? self.mainArm.getOpposite() : self.mainArm;
    }

    public static void attackArm(net.minecraft.client.renderer.entity.state.ArmedEntityRenderState self, HumanoidArm arm) {
        InteractionHand hand = arm == self.mainArm ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        LivingEntity.SwingDescription swing = self.currentSwing;
        if (swing != null) {
            self.currentSwing = new LivingEntity.SwingDescription(hand, swing.animation(), swing.durationTicks());
        } else if (hand == InteractionHand.OFF_HAND) {
            // Keep the old field's arm choice without starting an animation.
            self.currentSwing = new LivingEntity.SwingDescription(hand, SwingAnimation.DEFAULT, 0);
        }
    }
}
