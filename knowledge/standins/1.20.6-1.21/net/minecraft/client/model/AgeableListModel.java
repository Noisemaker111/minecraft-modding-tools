package mmt.standin.net.minecraft.client.model;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;

/**
 * Both releases implement the head and body passes in AgeableListModel. Its 1.20.6 tint was four
 * floats and its 1.21 tint is packed in the same format as Model.renderToBuffer.
 * NeoForge's 1.21 primer (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md,
 * CC BY 4.0) says "Model#renderToBuffer now takes in an integer representing the ARGB tint instead of four floats".
 */
public final class AgeableListModel {
    private AgeableListModel() {}

    public static void renderToBuffer(net.minecraft.client.model.AgeableListModel self, PoseStack pose, VertexConsumer consumer, int light, int overlay, float red, float green, float blue, float alpha) {
        self.renderToBuffer(pose, consumer, light, overlay, FastColor.ARGB32.colorFromFloat(alpha, red, green, blue));
    }
}
