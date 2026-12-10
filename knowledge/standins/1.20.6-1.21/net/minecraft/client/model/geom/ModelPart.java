package mmt.standin.net.minecraft.client.model.geom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor;

/**
 * ModelPart.render propagates the tint to each cube and child in both 1.20.6 and 1.21. The 1.21
 * overload packs the four old channels as ARGB, as with Model.renderToBuffer in NeoForge's primer
 * (https://github.com/neoforged/.github/blob/main/primers/1.21/index.md, CC BY 4.0).
 */
public final class ModelPart {
    private ModelPart() {}

    public static void render(net.minecraft.client.model.geom.ModelPart self, PoseStack pose, VertexConsumer consumer, int light, int overlay, float red, float green, float blue, float alpha) {
        self.render(pose, consumer, light, overlay, FastColor.ARGB32.colorFromFloat(alpha, red, green, blue));
    }
}
