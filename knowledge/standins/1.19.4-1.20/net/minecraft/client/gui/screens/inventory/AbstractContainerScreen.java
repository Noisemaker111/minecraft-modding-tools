package mmt.standin.net.minecraft.client.gui.screens.inventory;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

/**
 * The 1.19.4 render(PoseStack, int, int, float) path for container screens. The corresponding method in 1.20
 * takes GuiGraphics. Direct subclasses retain the old overload for super calls, and ordinary calls
 * dispatch to the receiver's 1.20 implementation.
 * Fabric's 1.20 migration post documents the change (https://fabricmc.net/2023/05/25/120.html).
 */
public abstract class AbstractContainerScreen extends net.minecraft.client.gui.screens.inventory.AbstractContainerScreen {
    public AbstractContainerScreen(AbstractContainerMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    public void render(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }

    protected void renderTooltip(PoseStack pose, int mouseX, int mouseY) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        super.renderTooltip(graphics, mouseX, mouseY);
        graphics.flush();
    }

    public static void render(net.minecraft.client.gui.screens.inventory.AbstractContainerScreen self, PoseStack pose, int mouseX, int mouseY, float partialTick) {
        GuiGraphics graphics = mmt.standin.net.minecraft.client.gui.GuiGraphics.at(pose);
        self.render(graphics, mouseX, mouseY, partialTick);
        graphics.flush();
    }
}
