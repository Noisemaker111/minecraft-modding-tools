package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox.OnValueChange;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 1.20.2's Checkbox constructor took explicit dimensions and could hide the visual label while keeping its narration.
 * 1.20.3's constructor takes a font and a callback. Use its selection and narration with the old dimensions and label.
 */
public final class Checkbox {

    private Checkbox() {}

    public static net.minecraft.client.gui.components.Checkbox init(int x, int y, int width, int height, Component message, boolean selected) {
        return init(x, y, width, height, message, selected, true);
    }

    public static net.minecraft.client.gui.components.Checkbox init(int x, int y, int width, int height, Component message, boolean selected, boolean showLabel) {
        return new SizedCheckbox(x, y, width, height, message, selected, showLabel);
    }

    private static final class SizedCheckbox extends net.minecraft.client.gui.components.Checkbox {

        private static final ResourceLocation BOX = new ResourceLocation("widget/checkbox");
        private static final ResourceLocation FOCUSED = new ResourceLocation("widget/checkbox_highlighted");
        private static final ResourceLocation SELECTED = new ResourceLocation("widget/checkbox_selected");
        private static final ResourceLocation SELECTED_FOCUSED = new ResourceLocation("widget/checkbox_selected_highlighted");
        private final boolean showLabel;

        private SizedCheckbox(int x, int y, int width, int height, Component message, boolean selected, boolean showLabel) {
            super(x, y, message, Minecraft.getInstance().font, selected, OnValueChange.NOP);
            setWidth(width);
            setHeight(height);
            this.showLabel = showLabel;
        }

        @Override
        public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            RenderSystem.enableDepthTest();
            graphics.setColor(1.0F, 1.0F, 1.0F, alpha);
            RenderSystem.enableBlend();
            ResourceLocation sprite;
            if (selected()) {
                sprite = isFocused() ? SELECTED_FOCUSED : SELECTED;
            } else {
                sprite = isFocused() ? FOCUSED : BOX;
            }
            graphics.blitSprite(sprite, getX(), getY(), 20, getHeight());
            graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            if (showLabel) {
                int color = 0xe0e0e0 | Mth.ceil(alpha * 255.0F) << 24;
                graphics.drawString(Minecraft.getInstance().font, getMessage(), getX() + 24, getY() + (getHeight() - 8) / 2, color);
            }
        }
    }
}
