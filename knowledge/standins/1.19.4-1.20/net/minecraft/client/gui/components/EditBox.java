package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/**
 * The 1.19.4 renderWidget(PoseStack, int, int, float) path for edit boxes. The corresponding method in 1.20
 * takes GuiGraphics. Direct subclasses retain the old overload for super calls, and ordinary calls
 * dispatch to the receiver's 1.20 implementation.
 * Fabric's 1.20 migration post documents the change (https://fabricmc.net/2023/05/25/120.html).
 */
public class EditBox extends net.minecraft.client.gui.components.EditBox {
    public EditBox(Font font, int x, int y, int width, int height, Component message) {
        super(font, x, y, width, height, message);
    }

    public EditBox(Font font, int x, int y, int width, int height, net.minecraft.client.gui.components.EditBox previous, Component message) {
        super(font, x, y, width, height, previous, message);
    }

    public void renderWidget(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        super.renderWidget(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }

    public static void renderWidget(net.minecraft.client.gui.components.EditBox self, PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        self.renderWidget(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }
}
