package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import org.joml.Vector2i;
import org.joml.Vector2ic;

/**
 * 1.19.3's BelowOrAboveWidgetTooltipPositioner on 1.19.2: the class itself, its code 1.19.3's as it reads, with the
 * widget's place read from 1.19.2's x and y fields (1.19.3's getX() and getY() read the same fields).
 *
 * Read from both releases: 1.19.3 places a widget's tooltip under it, or over it when it would pass the screen's bottom,
 * pulled left to stay on the screen. 1.19.2 has no tooltips placed by their widget.
 */
public final class BelowOrAboveWidgetTooltipPositioner implements ClientTooltipPositioner {

    private final AbstractWidget widget;

    public BelowOrAboveWidgetTooltipPositioner(AbstractWidget widget) {
        this.widget = widget;
    }

    @Override
    public Vector2ic positionTooltip(Screen screen, int x, int y, int width, int height) {
        Vector2i at = new Vector2i();
        at.x = widget.x + 3;
        at.y = widget.y + widget.getHeight() + 3 + 1;
        if (at.y + height + 3 > screen.height) {
            at.y = widget.y - height - 3 - 1;
        }
        if (at.x + width > screen.width) {
            at.x = Math.max(widget.x + widget.getWidth() - width - 3, 4);
        }
        return at;
    }
}
