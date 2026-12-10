package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner;

/**
 * 1.20.2's AbstractWidget manages tooltip delay and chooses a positioner using its bounds, hover and focus state.
 * 1.20.3 moved the delay and submission to Tooltip. Both positioners take a ScreenRectangle in place of the widget.
 * Fabric's 1.20.3 update post does not cover these methods.
 */
public final class AbstractWidget {

    private AbstractWidget() {}

    public static ClientTooltipPositioner createTooltipPositioner(net.minecraft.client.gui.components.AbstractWidget widget) {
        ScreenRectangle bounds = widget.getRectangle();
        if (!widget.isHovered() && widget.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            return new BelowOrAboveWidgetTooltipPositioner(bounds);
        }
        return new MenuTooltipPositioner(bounds);
    }

    public static void updateTooltip(net.minecraft.client.gui.components.AbstractWidget widget) {
        Tooltip tooltip = widget.getTooltip();
        if (tooltip != null) {
            tooltip.refreshTooltipForNextRenderPass(widget.isHovered(), widget.isFocused(), widget.getRectangle());
        }
    }
}
