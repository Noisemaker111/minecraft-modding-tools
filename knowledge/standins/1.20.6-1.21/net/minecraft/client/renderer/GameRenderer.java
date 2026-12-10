package mmt.standin.net.minecraft.client.renderer;

import net.minecraft.client.renderer.ShaderInstance;

/**
 * GameRenderer loaded position_color_tex in 1.20.6 and uses position_tex_color
 * in 1.21. The shaders sample the same texture and multiply by the vertex color;
 * the replacement reads the attributes in the POSITION_TEX_COLOR layout.
 * NeoForge's 1.21 primer lists "minecraft:position_color_tex -> minecraft:position_tex_color":
 * https://github.com/neoforged/.github/blob/661686cd9d2fed1900368a9492ce81f11dca5664/primers/1.21/index.md
 */
public final class GameRenderer {
    private GameRenderer() {}

    public static ShaderInstance getPositionColorTexShader() {
        return net.minecraft.client.renderer.GameRenderer.getPositionTexColorShader();
    }
}
