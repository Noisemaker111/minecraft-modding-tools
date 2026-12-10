package mmt.standin.net.fabricmc.fabric.api.client.renderer.v1.mesh;

import net.minecraft.core.Direction;

/**
 * Fabric Renderer API 14's diffuseShade uses the quad's face when enabled and upward lighting when disabled.
 * Renderer API 17 replaces that bit with shadeDirectionOverride, matching 26.3's BakedQuad.MaterialInfo:
 * null uses the quad's face and UP supplies the lighting direction used by disabled shading in 26.2.
 */
public final class QuadEmitter {

    private QuadEmitter() {}

    public static net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter diffuseShade(
            net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter self, boolean shade) {
        return self.shadeDirectionOverride(shade ? null : Direction.UP);
    }
}
