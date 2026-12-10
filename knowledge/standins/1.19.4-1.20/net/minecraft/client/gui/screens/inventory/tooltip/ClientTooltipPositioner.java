package mmt.standin.net.minecraft.client.gui.screens.inventory.tooltip;

import net.minecraft.client.gui.screens.Screen;
import org.joml.Vector2ic;

/**
 * In the 1.19.4 game jar the tooltip positioner used the Screen for its width and height. The 1.20
 * game jar passes those dimensions as the first two arguments to positionTooltip.
 */
public final class ClientTooltipPositioner {
    private ClientTooltipPositioner() {}

    public static Vector2ic positionTooltip(net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner self,
                                            Screen screen, int mouseX, int mouseY, int width, int height) {
        return self.positionTooltip(screen.width, screen.height, mouseX, mouseY, width, height);
    }
}
