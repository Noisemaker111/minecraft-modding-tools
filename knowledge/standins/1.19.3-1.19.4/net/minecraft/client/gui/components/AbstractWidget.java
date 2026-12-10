package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import mmt.standin.net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 1.19.3's AbstractWidget drawing and focus methods on 1.19.4.
 *
 * Read from both releases: 1.19.3's getYImage(hovered) picked the row of the widgets texture to draw: 0 inactive, 2
 * hovered, else 1; changeFocus(forward) toggled the widget's focus when it was active and visible and returned whether
 * it is now focused, else returned false. 1.19.4 dropped both: buttons pick their row in getTextureY, and focus is set
 * by the screen's focus path through setFocused(focused) and read with isFocused(). These are 1.19.3's bodies on the
 * widget's public active and visible fields and 1.19.4's setFocused and isFocused.
 * 1.19.3's render dispatched to renderButton, which drew the widget sprite, called its background hook and drew
 * the label. 1.19.4 dispatches to the abstract renderWidget and leaves that drawing to subclasses. Subclasses
 * written for 1.19.3 can still override renderButton or inherit its original implementation.
 *
 * Agrees with Fabric's 1.19.4 post (https://fabricmc.net/2023/03/01/1194.html): "GUI code has received changes to
 * support new keyboard navigation. After each keyboard navigation, the game recalculates the focused element".
 */
public abstract class AbstractWidget extends net.minecraft.client.gui.components.AbstractWidget {

    public AbstractWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Override
    public void renderWidget(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        renderButton(pose, mouseX, mouseY, partialTick);
    }

    public void renderButton(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        Minecraft client = Minecraft.getInstance();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, WIDGETS_LOCATION);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, alpha);
        int textureY = 46 + getYImage(isHoveredOrFocused()) * 20;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        int halfWidth = width / 2;
        GuiComponent.blit(this, pose, getX(), getY(), 0, textureY, halfWidth, height);
        GuiComponent.blit(this, pose, getX() + halfWidth, getY(), 200 - halfWidth, textureY, halfWidth, height);
        renderBg(pose, client, mouseX, mouseY);
        int color = active ? 0xFFFFFF : 0xA0A0A0;
        drawCenteredString(pose, client.font, getMessage(), getX() + halfWidth, getY() + (height - 8) / 2,
                color | Mth.ceil(alpha * 255.0F) << 24);
    }

    protected int getYImage(boolean hovered) {
        return getYImage(this, hovered);
    }

    protected void renderBg(PoseStack pose, Minecraft client, int mouseX, int mouseY) {
        // The old base widget's background hook did not draw anything.
    }

    public static void renderBg(net.minecraft.client.gui.components.AbstractWidget self, PoseStack pose, Minecraft client, int mouseX, int mouseY) {
        // Calls to the old base implementation from subclasses of surviving game widgets.
        java.util.Objects.requireNonNull(self);
    }

    public static int getYImage(net.minecraft.client.gui.components.AbstractWidget self, boolean hovered) {
        if (!self.active) {
            return 0;
        }
        return hovered ? 2 : 1;
    }

    public static boolean changeFocus(net.minecraft.client.gui.components.AbstractWidget self, boolean forward) {
        if (!self.active || !self.visible) {
            return false;
        }
        self.setFocused(!self.isFocused());
        return self.isFocused();
    }
}
