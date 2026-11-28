package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import net.minecraft.client.gui.screens.Screen;
import org.joml.Vector2i;
import org.joml.Vector2ic;

/**
 * 1.19.3's DefaultTooltipPositioner on 1.19.2: the class itself, its code 1.19.3's as it reads.
 *
 * Read from both releases: 1.19.3's places a tooltip right of the mouse, or left of it (at least 4 from the edge) when
 * it would pass the screen's right side, and moves it up when it would pass the bottom. 1.19.2 placed tooltips inline
 * in Screen.renderTooltipInternal with nearly the same rule (no 4 margin, 6 rather than 3 at the bottom); this is
 * 1.19.3's, as a 1.19.3 mod asking for it expects.
 */
public final class DefaultTooltipPositioner implements ClientTooltipPositioner {

    public static final ClientTooltipPositioner INSTANCE = new DefaultTooltipPositioner();

    private DefaultTooltipPositioner() {}

    @Override
    public Vector2ic positionTooltip(Screen screen, int x, int y, int width, int height) {
        Vector2i at = new Vector2i(x, y);
        if (at.x + width > screen.width) {
            at.x = Math.max(at.x - 24 - width, 4);
        }
        int tall = height + 3;
        if (at.y + tall > screen.height) {
            at.y = screen.height - tall;
        }
        return at;
    }
}
