package mmt.standin.net.minecraft.client.gui.screens;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.OptionsList;
import net.minecraft.client.gui.components.Tooltip;

/**
 * 1.19.2 tooltipAt read a hovered option widget's TooltipAccessor. In 1.19.3 the same
 * hit test finds the widget, and its Tooltip owns the formatted lines.
 */
public final class OptionsSubScreen {

    private OptionsSubScreen() {}

    public static List tooltipAt(OptionsList options, int mouseX, int mouseY) {
        AbstractWidget widget = (AbstractWidget) options.getMouseOver(mouseX, mouseY).orElse(null);
        if (widget == null) {
            return List.of();
        }
        Tooltip tooltip = widget.tooltip;
        return tooltip == null ? List.of() : tooltip.toCharSequence(Minecraft.getInstance());
    }
}
