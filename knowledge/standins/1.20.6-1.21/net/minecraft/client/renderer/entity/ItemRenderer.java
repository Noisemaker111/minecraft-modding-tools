package mmt.standin.net.minecraft.client.renderer.entity;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexMultiConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/**
 * 1.20.6's armor foil combined the base consumer with either armorEntityGlint or armorGlint.
 * 1.21's helper still combines armorEntityGlint with the base consumer. Its remaining generic
 * item glint layer supplies the foil for the old item branch.
 * Verified against ItemRenderer and RenderType from both game jars.
 */
public final class ItemRenderer {
    private ItemRenderer() {}

    public static VertexConsumer getArmorFoilBuffer(MultiBufferSource source, RenderType type, boolean itemGlint, boolean foil) {
        if (itemGlint && foil) {
            return VertexMultiConsumer.create(source.getBuffer(RenderType.glint()), source.getBuffer(type));
        }
        return net.minecraft.client.renderer.entity.ItemRenderer.getArmorFoilBuffer(source, type, foil);
    }
}
