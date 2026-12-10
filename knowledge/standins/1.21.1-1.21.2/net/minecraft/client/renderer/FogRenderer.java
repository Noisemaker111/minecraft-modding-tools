package mmt.standin.net.minecraft.client.renderer;

import com.mojang.blaze3d.systems.RenderSystem;

/**
 * 1.21.1's FogRenderer.fogRed, fogGreen, fogBlue static fields on 1.21.2.
 *
 * Read from both releases: 1.21.1 stored the active fog color in static fields FogRenderer.fogRed/fogGreen/fogBlue.
 * 1.21.2 moved active fog color into RenderSystem.getShaderFog() (FogParameters.red/green/blue()).
 *
 * Agrees with NeoForge's 1.21.1 -> 1.21.2 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.2/index.md, CC BY 4.0): fog color and distance fields moved to FogParameters on RenderSystem.
 */
public final class FogRenderer {

    private FogRenderer() {}

    public static float fogRed() {
        return RenderSystem.getShaderFog().red();
    }

    public static float fogGreen() {
        return RenderSystem.getShaderFog().green();
    }

    public static float fogBlue() {
        return RenderSystem.getShaderFog().blue();
    }
}
