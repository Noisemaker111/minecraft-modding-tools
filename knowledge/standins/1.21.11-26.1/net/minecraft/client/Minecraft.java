package mmt.standin.net.minecraft.client;

import java.util.Objects;
import mmt.standin.net.minecraft.client.renderer.entity.ItemRenderer;

/**
 * Minecraft 1.21.11 exposed its stateless ItemRenderer singleton. In 26.1 the item drawing
 * operations live on ItemFeatureRenderer. The old getter supplies the legacy API over those operations.
 */
public final class Minecraft {

    private static final ItemRenderer ITEM_RENDERER = new ItemRenderer();

    private Minecraft() {}

    public static ItemRenderer getItemRenderer(net.minecraft.client.Minecraft self) {
        Objects.requireNonNull(self);
        return ITEM_RENDERER;
    }
}
