package mmt.standin.net.fabricmc.fabric.api.client.screen.v1;

import java.util.Objects;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.entity.ItemRenderer;

/**
 * Fabric API 0.87.2's Screens.getItemRenderer read the renderer from the screen through a mixin accessor.
 * The field and accessor are gone in Fabric API 0.83.0 for Minecraft 1.20. The renderer remains on the client.
 */
public final class Screens {
    private Screens() {}

    public static ItemRenderer getItemRenderer(Screen screen) {
        Objects.requireNonNull(screen, "Screen cannot be null");
        return mmt.standin.net.minecraft.client.gui.screens.Screen.itemRenderer(screen);
    }
}
