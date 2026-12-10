package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.network.chat.TextComponent;

/**
 * The 1.15.2 slider constructor retains Options and sets an empty label. In 1.16 the slider no longer uses Options
 * and accepts a label Component. Retain the old field for subclasses and pass the same empty label to the new slider.
 */
public abstract class AbstractSliderButton extends net.minecraft.client.gui.components.AbstractSliderButton {

    protected final Options options;

    protected AbstractSliderButton(int x, int y, int width, int height, double value) {
        this(Minecraft.getInstance().options, x, y, width, height, value);
    }

    protected AbstractSliderButton(Options options, int x, int y, int width, int height, double value) {
        super(x, y, width, height, TextComponent.EMPTY, value);
        this.options = options;
    }

    protected void renderBg(Minecraft minecraft, int mouseX, int mouseY) {
        super.renderBg(new PoseStack(), minecraft, mouseX, mouseY);
    }
}
