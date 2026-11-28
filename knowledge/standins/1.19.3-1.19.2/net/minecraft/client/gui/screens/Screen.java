package mmt.standin.net.minecraft.client.gui.screens;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Matrix4f;
import java.util.List;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.joml.Vector2ic;

/**
 * 1.19.3's Screen.renderTooltipInternal(PoseStack, List, int, int, ClientTooltipPositioner) on 1.19.2's
 * renderTooltipInternal(PoseStack, List, int, int).
 *
 * Read from both releases: the two bodies are the same but for where the tooltip goes. Both measure the components,
 * start 12 right of and 12 above the mouse, then 1.19.3 asks the positioner for the corner where 1.19.2 moved it
 * inline; both draw the same nine gradients at depth 400 (1.19.3's TooltipRenderUtil.renderTooltipBackground draws the
 * rectangles 1.19.2's nine fillGradient calls draw), then the texts 400 forward, then the images. This is that body with
 * the positioner's corner and 1.19.2's own calls.
 */
public final class Screen {

    private Screen() {}

    public static void renderTooltipInternal(net.minecraft.client.gui.screens.Screen self, PoseStack pose, List components, int mouseX, int mouseY, ClientTooltipPositioner positioner) {
        if (components.isEmpty()) {
            return;
        }
        int width = 0;
        int height = components.size() == 1 ? -2 : 0;
        for (Object o : components) {
            ClientTooltipComponent c = (ClientTooltipComponent) o;
            width = Math.max(width, c.getWidth(self.font));
            height += c.getHeight();
        }
        Vector2ic at = positioner.positionTooltip(self, mouseX + 12, mouseY - 12, width, height);
        int x = at.x();
        int y = at.y();
        pose.pushPose();
        float blitOffset = self.itemRenderer.blitOffset;
        self.itemRenderer.blitOffset = 400.0F;
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f matrix = pose.last().pose();
        int back = -267386864;
        int top = 1347420415;
        int bottom = 1344798847;
        GuiComponent.fillGradient(matrix, buffer, x - 3, y - 4, x + width + 3, y - 3, 400, back, back);
        GuiComponent.fillGradient(matrix, buffer, x - 3, y + height + 3, x + width + 3, y + height + 4, 400, back, back);
        GuiComponent.fillGradient(matrix, buffer, x - 3, y - 3, x + width + 3, y + height + 3, 400, back, back);
        GuiComponent.fillGradient(matrix, buffer, x - 4, y - 3, x - 3, y + height + 3, 400, back, back);
        GuiComponent.fillGradient(matrix, buffer, x + width + 3, y - 3, x + width + 4, y + height + 3, 400, back, back);
        GuiComponent.fillGradient(matrix, buffer, x - 3, y - 3 + 1, x - 3 + 1, y + height + 3 - 1, 400, top, bottom);
        GuiComponent.fillGradient(matrix, buffer, x + width + 2, y - 3 + 1, x + width + 3, y + height + 3 - 1, 400, top, bottom);
        GuiComponent.fillGradient(matrix, buffer, x - 3, y - 3, x + width + 3, y - 3 + 1, 400, top, top);
        GuiComponent.fillGradient(matrix, buffer, x - 3, y + height + 2, x + width + 3, y + height + 3, 400, bottom, bottom);
        RenderSystem.enableDepthTest();
        RenderSystem.disableTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        BufferUploader.drawWithShader(buffer.end());
        RenderSystem.disableBlend();
        RenderSystem.enableTexture();
        MultiBufferSource.BufferSource source = MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        pose.translate(0.0, 0.0, 400.0);
        int line = y;
        for (int i = 0; i < components.size(); i++) {
            ClientTooltipComponent c = (ClientTooltipComponent) components.get(i);
            c.renderText(self.font, x, line, matrix, source);
            line += c.getHeight() + (i == 0 ? 2 : 0);
        }
        source.endBatch();
        pose.popPose();
        line = y;
        for (int i = 0; i < components.size(); i++) {
            ClientTooltipComponent c = (ClientTooltipComponent) components.get(i);
            c.renderImage(self.font, x, line, pose, self.itemRenderer, 400);
            line += c.getHeight() + (i == 0 ? 2 : 0);
        }
        self.itemRenderer.blitOffset = blitOffset;
    }
}
