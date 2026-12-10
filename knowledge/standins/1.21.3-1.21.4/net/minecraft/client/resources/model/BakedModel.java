package mmt.standin.net.minecraft.client.resources.model;

import mmt.standin.net.minecraft.client.renderer.entity.ItemRenderer.ResolvedModel;

/**
 * 1.21.3 used isCustomRenderer to route built-in item models to the special renderer. NeoForge's 1.21.4
 * primer (CC BY 4.0) describes how special models now supply a render method instead of a baked model.
 * A baked block model still has the ordinary rendering path. The legacy item view carries the special layer flag.
 */
public final class BakedModel {
    private BakedModel() {}

    public static boolean isCustomRenderer(net.minecraft.client.resources.model.BakedModel self) {
        return self instanceof ResolvedModel model && model.special();
    }
}
