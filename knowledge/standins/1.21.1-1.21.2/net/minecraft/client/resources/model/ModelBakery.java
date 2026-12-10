package mmt.standin.net.minecraft.client.resources.model;

import net.minecraft.client.resources.model.MissingBlockModel;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.21.1's ModelBakery.MISSING_MODEL_LOCATION on 1.21.2.
 *
 * Read from both releases: 1.21.1 defined MISSING_MODEL_LOCATION on ModelBakery as ResourceLocation("builtin/missing").
 * 1.21.2 moved it to MissingBlockModel.LOCATION.
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): ModelBakery.MISSING_MODEL_LOCATION moved to MissingBlockModel.LOCATION.
 */
public final class ModelBakery {

    private ModelBakery() {}

    public static ResourceLocation MISSING_MODEL_LOCATION() {
        return MissingBlockModel.LOCATION;
    }
}
