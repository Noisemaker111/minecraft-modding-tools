package mmt.standin.net.fabricmc.fabric.impl.client.indigo.renderer;

import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.impl.client.indigo.renderer.material.MaterialViewImpl;

/**
 * Fabric API 0.76.1+1.19.3 Indigo materials had one sprite and blendMode(int) read its blend bits without using
 * the index. In 0.87.2+1.19.4 the new Indigo render material and finder inherit blendMode() from MaterialViewImpl,
 * where it reads the same part of the material. Use the single blend mode for every old index as before.
 */
public final class RenderMaterialImpl {

    private RenderMaterialImpl() {}

    public static BlendMode blendMode(MaterialViewImpl self, int spriteIndex) {
        return self.blendMode();
    }
}
