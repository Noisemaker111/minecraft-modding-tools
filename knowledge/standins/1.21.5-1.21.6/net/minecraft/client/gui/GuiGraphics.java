package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import mmt.standin.com.mojang.blaze3d.systems.RenderSystem.GuiTint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2fStack;
import org.joml.Quaternionfc;

/**
 * 1.21.5's GuiGraphics on 1.21.6.
 *
 * Read from both releases: 1.21.5's GuiGraphics drew at once into a buffer source through a 3D PoseStack (pose()), whose
 * pushes, translations, scales and rotations moved every later draw, z only ordering them; flush() drew what was batched
 * so later draws came on top; blit(renderTypeFor, texture, x, y, u, v, width, height, [regionWidth, regionHeight,]
 * textureWidth, textureHeight, color) drew with renderTypeFor(texture); drawString returned the x where the text ended
 * (x + font.width(text), + 1 with a shadow) and drew a colour with no alpha as opaque (Font.adjustColor). 1.21.6 records
 * draws into a GuiRenderState and orders them itself, putting each draw above any earlier one it overlaps
 * (GuiRenderState.findAppropriateNode), so there is nothing to flush; pose() is a 2D Matrix3x2fStack; blit takes the
 * RenderPipeline a render type was made with in the same argument order (the pipeline held by the composite type);
 * drawString
 * returns nothing and skips a colour whose alpha is 0. So pose() gives, per GuiGraphics, a PoseStack whose pushes, pops,
 * translations, scales and z-rotations are also made on the 2D stack, z dropped as 1.21.6's own code drops it.
 * The old sprite callback took the sprite's atlas texture location; pass that same location before entrusting the new
 * blitSprite overloads with clipping and scaling. The old integer z offsets on fills, gradients and items only affected
 * depth, so the new GUI submits those shapes and items through the matching flat overloads.
 * The old texture draws used the current RenderSystem shader color together with the vertex tint. The new
 * blit and blitSprite overloads capture an explicit ARGB value for each draw.
 *
 * Agrees with NeoForge's 1.21.5 -> 1.21.6 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md, CC BY 4.0): "pose now returns a Matrix3x2fStack", "flush is removed", "All methods no longer take in a RenderType, VertexConsumer, or Function<ResourceLocation, RenderType>, instead specifying a RenderPipeline", "drawString, drawStringWithBackdrop no longer returns anything", "draw*String methods must now pass in an ARGB value, where A cannot be 0".
 */
public final class GuiGraphics {

    private static final Map<net.minecraft.client.gui.GuiGraphics, PoseStack> POSES = Collections.synchronizedMap(new WeakHashMap<>());

    private GuiGraphics() {}

    public static PoseStack pose(net.minecraft.client.gui.GuiGraphics self) {
        return POSES.computeIfAbsent(self, graphics -> new GuiGraphics$Pose(graphics.pose()));
    }

    public static void flush(net.minecraft.client.gui.GuiGraphics self) {
    }

    /** Use the same pipeline for vanilla and mod-created composite render types. */
    private static RenderPipeline pipeline(Function renderTypeFor, ResourceLocation texture) {
        Object type = renderTypeFor.apply(texture);
        if (type instanceof RenderType.CompositeRenderType composite) {
            return composite.renderPipeline;
        }
        return RenderPipelines.GUI_TEXTURED;
    }

    public static void blit(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight, int color) {
        self.blit(pipeline(renderTypeFor, texture), texture, x, y, u, v, width, height, textureWidth, textureHeight, GuiTint.apply(color));
    }

    public static void blit(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int textureWidth, int textureHeight) {
        blit(self, renderTypeFor, texture, x, y, u, v, width, height, textureWidth, textureHeight, -1);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int regionWidth, int regionHeight, int textureWidth, int textureHeight) {
        blit(self, renderTypeFor, texture, x, y, u, v, width, height, regionWidth, regionHeight, textureWidth, textureHeight, -1);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation texture, int x, int y, float u, float v, int width, int height, int regionWidth, int regionHeight, int textureWidth, int textureHeight, int color) {
        self.blit(pipeline(renderTypeFor, texture), texture, x, y, u, v, width, height, regionWidth, regionHeight, textureWidth, textureHeight, GuiTint.apply(color));
    }

    private static RenderPipeline spritePipeline(Function renderTypeFor, ResourceLocation sprite) {
        TextureAtlasSprite atlasSprite = Minecraft.getInstance().getGuiSprites().getSprite(sprite);
        return pipeline(renderTypeFor, atlasSprite.atlasLocation());
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation sprite, int x, int y, int width, int height) {
        blitSprite(self, renderTypeFor, sprite, x, y, width, height, -1);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation sprite, int x, int y, int width, int height, int color) {
        self.blitSprite(spritePipeline(renderTypeFor, sprite), sprite, x, y, width, height, GuiTint.apply(color));
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, ResourceLocation sprite, int regionWidth, int regionHeight, int u, int v, int x, int y, int width, int height) {
        self.blitSprite(spritePipeline(renderTypeFor, sprite), sprite, regionWidth, regionHeight, u, v, x, y, width, height, GuiTint.apply(-1));
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, TextureAtlasSprite sprite, int x, int y, int width, int height) {
        blitSprite(self, renderTypeFor, sprite, x, y, width, height, -1);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphics self, Function renderTypeFor, TextureAtlasSprite sprite, int x, int y, int width, int height, int color) {
        if (width != 0 && height != 0) {
            self.blitSprite(pipeline(renderTypeFor, sprite.atlasLocation()), sprite, x, y, width, height, GuiTint.apply(color));
        }
    }

    public static void fill(net.minecraft.client.gui.GuiGraphics self, int x1, int y1, int x2, int y2, int z, int color) {
        self.fill(x1, y1, x2, y2, GuiTint.apply(color));
    }

    public static void fillGradient(net.minecraft.client.gui.GuiGraphics self, int x1, int y1, int x2, int y2, int z, int startColor, int endColor) {
        self.fillGradient(x1, y1, x2, y2, GuiTint.apply(startColor), GuiTint.apply(endColor));
    }

    public static void renderItem(net.minecraft.client.gui.GuiGraphics self, ItemStack item, int x, int y, int seed, int z) {
        self.renderItem(item, x, y, seed);
    }

    private static int opaque(int color) {
        return (color & 0xFC000000) == 0 ? color | 0xFF000000 : color;
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        self.drawString(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, FormattedCharSequence text, int x, int y, int color) {
        return drawString(self, font, text, x, y, color, true);
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, String text, int x, int y, int color, boolean shadow) {
        if (text == null) {
            return 0;
        }
        self.drawString(font, text, x, y, opaque(color), shadow);
        return x + font.width(text) + (shadow ? 1 : 0);
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, String text, int x, int y, int color) {
        return drawString(self, font, text, x, y, color, true);
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, Component text, int x, int y, int color, boolean shadow) {
        return drawString(self, font, text.getVisualOrderText(), x, y, color, shadow);
    }

    public static int drawString(net.minecraft.client.gui.GuiGraphics self, Font font, Component text, int x, int y, int color) {
        return drawString(self, font, text.getVisualOrderText(), x, y, color, true);
    }

    public static int drawStringWithBackdrop(net.minecraft.client.gui.GuiGraphics self, Font font, Component text, int x, int y, int width, int color) {
        int backdrop = Minecraft.getInstance().options.getBackgroundColor(0.0F);
        if (backdrop != 0) {
            int padding = 2;
            self.fill(x - padding, y - padding, x + width + padding, y + font.lineHeight + padding, ARGB.multiply(backdrop, color));
        }
        return drawString(self, font, text, x, y, color, true);
    }
}

/** A PoseStack that makes each push, pop, translation, scale and z-rotation on the GUI's 2D stack too. */
final class GuiGraphics$Pose extends PoseStack {

    private final Matrix3x2fStack gui;

    GuiGraphics$Pose(Matrix3x2fStack gui) {
        this.gui = gui;
    }

    @Override
    public void pushPose() {
        super.pushPose();
        this.gui.pushMatrix();
    }

    @Override
    public void popPose() {
        super.popPose();
        this.gui.popMatrix();
    }

    @Override
    public void translate(float x, float y, float z) {
        super.translate(x, y, z);
        this.gui.translate(x, y);
    }

    @Override
    public void translate(double x, double y, double z) {
        this.translate((float) x, (float) y, (float) z);
    }

    @Override
    public void scale(float x, float y, float z) {
        super.scale(x, y, z);
        this.gui.scale(x, y);
    }

    @Override
    public void mulPose(Quaternionfc rotation) {
        super.mulPose(rotation);
        float x = rotation.x();
        float y = rotation.y();
        float z = rotation.z();
        float w = rotation.w();
        this.gui.rotate((float) Math.atan2(2.0 * (w * z + x * y), 1.0 - 2.0 * (y * y + z * z)));
    }

    @Override
    public void setIdentity() {
        super.setIdentity();
        this.gui.identity();
    }
}
