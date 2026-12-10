package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.entity.ItemRenderer;

/**
 * 1.19.4's tooltip image drawing on 1.20. The two game jars show renderImage moving from a pose and
 * item renderer to GuiGraphics, which gets the same client renderer from Minecraft.
 */
public final class ClientTooltipComponent {
    private ClientTooltipComponent() {}

    public static void renderImage(net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent self,
                                   Font font, int x, int y, PoseStack pose, ItemRenderer itemRenderer) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        self.renderImage(font, x, y, graphics);
        graphics.flush();
    }
}
