package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * 1.19.3's Button.Builder on 1.19.2: the class itself, its setters 1.19.3's as they read.
 *
 * Read from both releases: 1.19.3 made Button's constructor protected and builds buttons through this builder (place
 * and size, 150 by 20 unless set, a tooltip, a narration). 1.19.2 builds a button with its public constructor
 * Button(x, y, width, height, message, onPress, onTooltip), so build() makes that one: its OnTooltip draws the tooltip
 * the button has (AbstractWidget.setTooltip, here or later) as 1.19.2's buttons draw theirs, on the screen showing. A
 * narration other than the default makes a 1.19.2 button whose createNarrationMessage hands it the default one, as
 * 1.19.3's Button does.
 *
 * Not exact: the tooltip shows while the button is hovered or focused, at once and under the mouse, as 1.19.2's button
 * tooltips do; 1.19.3 waits the widget's tooltip delay and places a focused button's under the button.
 */
public final class Button$Builder {

    private final Component message;
    private final Button.OnPress onPress;
    private Tooltip tooltip;
    private int x;
    private int y;
    private int width = 150;
    private int height = 20;
    private Button$CreateNarration createNarration;

    public Button$Builder(Component message, Button.OnPress onPress) {
        this.message = message;
        this.onPress = onPress;
    }

    public Button$Builder pos(int x, int y) {
        this.x = x;
        this.y = y;
        return this;
    }

    public Button$Builder width(int width) {
        this.width = width;
        return this;
    }

    public Button$Builder size(int width, int height) {
        this.width = width;
        this.height = height;
        return this;
    }

    public Button$Builder bounds(int x, int y, int width, int height) {
        return pos(x, y).size(width, height);
    }

    public Button$Builder tooltip(Tooltip tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    public Button$Builder createNarration(Button$CreateNarration createNarration) {
        this.createNarration = createNarration;
        return this;
    }

    public Button build() {
        Button.OnTooltip shown = Button$Builder::drawTooltip;
        Button button = createNarration == null || createNarration == mmt.standin.net.minecraft.client.gui.components.Button.DEFAULT_NARRATION()
            ? new Button(x, y, width, height, message, onPress, shown)
            : new Narrated(x, y, width, height, message, onPress, shown, createNarration);
        mmt.standin.net.minecraft.client.gui.components.AbstractWidget.setTooltip(button, tooltip);
        return button;
    }

    private static void drawTooltip(Button button, PoseStack pose, int mouseX, int mouseY) {
        Tooltip tooltip = mmt.standin.net.minecraft.client.gui.components.AbstractWidget.tooltip(button);
        Minecraft minecraft = Minecraft.getInstance();
        if (tooltip != null && minecraft.screen != null) {
            minecraft.screen.renderTooltip(pose, tooltip.toCharSequence(minecraft), mouseX, mouseY);
        }
    }

    static final class Narrated extends Button {

        private final Button$CreateNarration narration;

        Narrated(int x, int y, int width, int height, Component message, Button.OnPress onPress, Button.OnTooltip shown, Button$CreateNarration narration) {
            super(x, y, width, height, message, onPress, shown);
            this.narration = narration;
        }

        @Override
        public MutableComponent createNarrationMessage() {
            Supplier fallback = () -> super.createNarrationMessage();
            return narration.createNarrationMessage(fallback);
        }
    }
}
