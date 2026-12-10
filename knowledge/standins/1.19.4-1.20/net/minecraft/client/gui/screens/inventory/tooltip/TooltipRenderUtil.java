package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.joml.Matrix4f;

/**
 * The 1.19.4 TooltipRenderUtil background and frame, which delegate each rectangle to the supplied painter.
 * The 1.20 game jar draws the same geometry through GuiGraphics and no longer accepts a painter or buffer.
 */
public final class TooltipRenderUtil {
    private static final int BACKGROUND = 0xF0100010;
    private static final int BORDER_TOP = 0x505000FF;
    private static final int BORDER_BOTTOM = 0x5028007F;

    private TooltipRenderUtil() {}

    @FunctionalInterface
    public interface BlitPainter {
        void blit(Matrix4f pose, BufferBuilder buffer, int left, int top, int right, int bottom, int z, int from, int to);
    }

    public static void renderTooltipBackground(BlitPainter painter, Matrix4f pose, BufferBuilder buffer,
                                               int x, int y, int width, int height, int z) {
        int left = x - 3;
        int top = y - 3;
        int right = x + width + 3;
        int bottom = y + height + 3;
        painter.blit(pose, buffer, left, top - 1, right, top, z, BACKGROUND, BACKGROUND);
        painter.blit(pose, buffer, left, bottom, right, bottom + 1, z, BACKGROUND, BACKGROUND);
        painter.blit(pose, buffer, left, top, right, bottom, z, BACKGROUND, BACKGROUND);
        painter.blit(pose, buffer, left - 1, top, left, bottom, z, BACKGROUND, BACKGROUND);
        painter.blit(pose, buffer, right, top, right + 1, bottom, z, BACKGROUND, BACKGROUND);
        painter.blit(pose, buffer, left, top + 1, left + 1, bottom - 1, z, BORDER_TOP, BORDER_BOTTOM);
        painter.blit(pose, buffer, right - 1, top + 1, right, bottom - 1, z, BORDER_TOP, BORDER_BOTTOM);
        painter.blit(pose, buffer, left, top, right, top + 1, z, BORDER_TOP, BORDER_TOP);
        painter.blit(pose, buffer, left, bottom - 1, right, bottom, z, BORDER_BOTTOM, BORDER_BOTTOM);
    }
}
