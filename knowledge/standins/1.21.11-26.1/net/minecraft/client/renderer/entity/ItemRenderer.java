package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.SheetedDecalTextureGenerator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import com.mojang.math.MatrixUtil;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.feature.ItemFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * The 1.21.11 ItemRenderer drew a list of quads through one requested render type, with light, overlay
 * and tint applied to every vertex. The 26.1 ItemFeatureRenderer chooses the render type per quad
 * and supplies the vertex inputs through QuadInstance. Keep the legacy caller's render type and pass
 * its vertex inputs the 26.1 way. The new renderer also owns the same foil textures and buffer selection.
 */
public class ItemRenderer {

    public static final Identifier ENCHANTED_GLINT_ARMOR = ItemFeatureRenderer.ENCHANTED_GLINT_ARMOR;
    public static final Identifier ENCHANTED_GLINT_ITEM = ItemFeatureRenderer.ENCHANTED_GLINT_ITEM;
    public static final float SPECIAL_FOIL_UI_SCALE = 0.5F;
    public static final float SPECIAL_FOIL_FIRST_PERSON_SCALE = 0.75F;
    public static final float SPECIAL_FOIL_TEXTURE_SCALE = 0.0078125F;
    public static final int NO_TINT = -1;

    public static VertexConsumer getFoilBuffer(MultiBufferSource buffers, RenderType type, boolean direct, boolean foil) {
        return ItemFeatureRenderer.getFoilBuffer(buffers, type, direct, foil);
    }

    public static List getFoilRenderTypes(RenderType type, boolean direct, boolean foil) {
        return foil ? List.of(type, ItemFeatureRenderer.getFoilRenderType(type, direct)) : List.of(type);
    }

    public static void renderItem(ItemDisplayContext context, PoseStack poses, MultiBufferSource buffers,
            int light, int overlay, int[] tints, List quads, RenderType type, FoilType foil) {
        VertexConsumer vertices;
        if (foil == FoilType.SPECIAL) {
            PoseStack.Pose foilPose = poses.last().copy();
            if (context == ItemDisplayContext.GUI) {
                MatrixUtil.mulComponentWise(foilPose.pose(), SPECIAL_FOIL_UI_SCALE);
            } else if (context.firstPerson()) {
                MatrixUtil.mulComponentWise(foilPose.pose(), SPECIAL_FOIL_FIRST_PERSON_SCALE);
            }
            RenderType foilType = ItemFeatureRenderer.getFoilRenderType(type, true);
            VertexConsumer glint = new SheetedDecalTextureGenerator(buffers.getBuffer(foilType), foilPose, SPECIAL_FOIL_TEXTURE_SCALE);
            vertices = VertexMultiConsumer.create(glint, buffers.getBuffer(type));
        } else {
            vertices = getFoilBuffer(buffers, type, true, foil != FoilType.NONE);
        }
        QuadInstance instance = new QuadInstance();
        instance.setLightCoords(light);
        instance.setOverlayCoords(overlay);
        PoseStack.Pose pose = poses.last();
        for (Object element : quads) {
            BakedQuad quad = (BakedQuad) element;
            int tint = quad.materialInfo().tintIndex();
            instance.setColor(tint >= 0 && tint < tints.length ? tints[tint] : NO_TINT);
            vertices.putBakedQuad(pose, quad, instance);
        }
    }
}
