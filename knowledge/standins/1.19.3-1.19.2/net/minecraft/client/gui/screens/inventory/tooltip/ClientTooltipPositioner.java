package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import net.minecraft.client.gui.screens.Screen;
import org.joml.Vector2ic;

/**
 * 1.19.3's ClientTooltipPositioner on 1.19.2: the class itself, which 1.19.2 does not have (its Screen places every
 * tooltip itself, inside renderTooltipInternal).
 *
 * Read from both releases: 1.19.3 split the placing out of Screen.renderTooltipInternal into this interface, given the
 * screen, the corner 12 right of and 12 above the mouse, and the tooltip's size; it answers the tooltip's corner as a
 * JOML Vector2ic (JOML is carried by the port on 1.19.2).
 */
public interface ClientTooltipPositioner {

    Vector2ic positionTooltip(Screen screen, int x, int y, int width, int height);
}
