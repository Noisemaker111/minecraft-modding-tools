package mmt.standin.net.minecraft.client.gui.components;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Consumer;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/**
 * 1.19.2's Button constructors and callback tooltips on 1.19.3.
 *
 * Read from both releases: 1.19.2's public Button(x, y, width, height, message, onPress) made a button with no tooltip,
 * narrated as its message. Its other constructor took an OnTooltip callback, invoked after rendering when hovered
 * or focused, and let the callback append narration hints. 1.19.3 builds plain buttons with Button.builder and has
 * AbstractWidget render and narrate its own component tooltip. The stand-in uses the plain builder where possible
 * and keeps the callback and its mouse coordinates on the subclass for the old constructor and old subclasses.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "`ButtonWidget` is now constructed using
 * a builder." (Button in Mojang's names.)
 */
public class Button extends net.minecraft.client.gui.components.Button {

    public interface OnTooltip {
        OnTooltip NONE = (button, pose, mouseX, mouseY) -> {};

        void onTooltip(net.minecraft.client.gui.components.Button button, PoseStack pose, int mouseX, int mouseY);

        default void narrateTooltip(Consumer<Component> narration) {}
    }

    public static final OnTooltip NO_TOOLTIP = OnTooltip.NONE;
    protected final OnTooltip onTooltip;

    public Button(int x, int y, int width, int height, Component message, OnPress onPress) {
        this(x, y, width, height, message, onPress, NO_TOOLTIP);
    }

    public Button(int x, int y, int width, int height, Component message, OnPress onPress, OnTooltip onTooltip) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.onTooltip = onTooltip;
    }

    public static net.minecraft.client.gui.components.Button init(int x, int y, int width, int height, Component message, net.minecraft.client.gui.components.Button.OnPress onPress) {
        return net.minecraft.client.gui.components.Button.builder(message, onPress).bounds(x, y, width, height).build();
    }

    public static net.minecraft.client.gui.components.Button init(int x, int y, int width, int height, Component message, OnPress onPress, OnTooltip onTooltip) {
        return new Button(x, y, width, height, message, onPress, onTooltip);
    }

    public static OnTooltip NO_TOOLTIP() {
        return NO_TOOLTIP;
    }

    public static OnTooltip onTooltip(net.minecraft.client.gui.components.Button self) {
        return self instanceof Button old ? old.onTooltip : NO_TOOLTIP;
    }

    public static void renderToolTip(net.minecraft.client.gui.components.Button self, PoseStack pose, int mouseX, int mouseY) {
        if (self instanceof Button old) {
            old.renderToolTip(pose, mouseX, mouseY);
        }
    }

    public void renderToolTip(PoseStack pose, int mouseX, int mouseY) {
        onTooltip.onTooltip(this, pose, mouseX, mouseY);
    }

    @Override
    public void renderButton(PoseStack pose, int mouseX, int mouseY, float partialTick) {
        super.renderButton(pose, mouseX, mouseY, partialTick);
        if (isHoveredOrFocused()) {
            renderToolTip(pose, mouseX, mouseY);
        }
    }

    @Override
    public void updateWidgetNarration(NarrationElementOutput narration) {
        super.updateWidgetNarration(narration);
        onTooltip.narrateTooltip(hint -> narration.add(NarratedElementType.HINT, hint));
    }
}
