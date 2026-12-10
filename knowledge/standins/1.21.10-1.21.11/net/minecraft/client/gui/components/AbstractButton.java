package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;

/**
 * 1.21.10's AbstractButton on 1.21.11. The old renderWidget drew the button sprite and scrolling label, then selected
 * the cursor. The new final renderWidget calls renderContents before handling the cursor. Supply its former default
 * contents for old subclasses and retain the old color and font arguments to renderString.
 *
 * NeoForge's 1.21.11 primer describes AbstractButton's renderWidget as final and its rendering work moving to renderContents:
 * https://github.com/neoforged/.github/blob/main/primers/1.21.11/index.md
 */
public abstract class AbstractButton extends net.minecraft.client.gui.components.AbstractButton {

    public AbstractButton(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message);
    }

    @Override
    public void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderDefaultSprite(graphics);
        int color = ARGB.color(alpha, active ? 0xffffffff : 0xffa0a0a0);
        renderString(graphics, Minecraft.getInstance().font, color);
    }

    public void renderString(GuiGraphics graphics, Font font, int color) {
        renderString(this, graphics, font, color);
    }

    public static void renderString(net.minecraft.client.gui.components.AbstractButton self, GuiGraphics graphics, Font font, int color) {
        AbstractWidget.renderScrollingString(self, graphics, font, 2, color);
    }
}
