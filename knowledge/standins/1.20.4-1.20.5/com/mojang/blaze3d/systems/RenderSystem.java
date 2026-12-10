package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix3f;
import org.joml.Matrix4fStack;

/**
 * 1.20.4's RenderSystem.getModelViewStack() on 1.20.5.
 *
 * Read from both releases: 1.20.4 kept the model-view matrix as a PoseStack; a mod pushed it, moved it (translate,
 * scale, mulPose, mulPoseMatrix, or the top pose's matrix itself), called applyModelViewMatrix() and popped it. 1.20.5
 * keeps it as a JOML Matrix4fStack, which is itself the current matrix (pushMatrix keeps a copy to go back to) and which
 * applyModelViewMatrix() reads the same way.
 *
 * So the old stack is a PoseStack over the new one: its only pose's matrix is the Matrix4fStack, so every move a
 * PoseStack makes on its top pose moves the model-view matrix, and pushPose and popPose push and pop it. Each call
 * gives a new view of the one stack, so a push through one view and a pop through another still pair. Unlike 1.20.4's,
 * clear() always answers true (JOML does not tell how deep its stack is), and the pose's normal matrix is the view's
 * own, which the model-view matrix never had a use for.
 *
 * Agrees with NeoForge's 1.20.4 -> 1.20.5 primer (https://github.com/neoforged/.github/blob/main/primers/1.20.5/index.md, CC BY 4.0): "`com.mojang.blaze3d.systems.RenderSystem#getModelViewStack` now returns a `Matrix4fStack`".
 */
public final class RenderSystem {

    private RenderSystem() {}

    public static PoseStack getModelViewStack() {
        return new ModelView(com.mojang.blaze3d.systems.RenderSystem.getModelViewStack());
    }

    static final class ModelView extends PoseStack {

        private final Matrix4fStack stack;

        ModelView(Matrix4fStack stack) {
            this.stack = stack;
            this.poseStack.clear();
            this.poseStack.addLast(new PoseStack.Pose(stack, new Matrix3f()));
        }

        @Override
        public void pushPose() {
            stack.pushMatrix();
        }

        @Override
        public void popPose() {
            stack.popMatrix();
        }
    }
}
