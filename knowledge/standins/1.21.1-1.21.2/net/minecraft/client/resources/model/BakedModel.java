package mmt.standin.net.minecraft.client.resources.model;

import mmt.standin.net.minecraft.client.renderer.block.model.ItemOverrides;

/**
 * 1.21.1's BakedModel.getOverrides() on 1.21.2.
 *
 * Read from both releases: 1.21.1 exposed BakedModel.getOverrides() returning ItemOverrides. 1.21.2 replaced it with
 * BakedModel.overrides() returning BakedOverrides.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): BakedModel#getOverrides -> BakedModel#overrides returning BakedOverrides.
 */
public final class BakedModel {

    private BakedModel() {}

    public static ItemOverrides getOverrides(net.minecraft.client.resources.model.BakedModel self) {
        return ItemOverrides.from(self.overrides());
    }
}
