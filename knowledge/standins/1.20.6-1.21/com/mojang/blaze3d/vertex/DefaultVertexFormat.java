package mmt.standin.com.mojang.blaze3d.vertex;

import com.mojang.blaze3d.vertex.VertexFormat;

/**
 * In 1.20.6 POSITION_COLOR_TEX laid out position, color and UV0 in that order.
 * The 1.21 vertex setters address the format's elements by offset, so the same
 * attributes can use POSITION_TEX_COLOR with its matching shader. The NeoForge
 * 1.21 primer lists "minecraft:position_color_tex -> minecraft:position_tex_color":
 * https://github.com/neoforged/.github/blob/661686cd9d2fed1900368a9492ce81f11dca5664/primers/1.21/index.md
 */
public final class DefaultVertexFormat {
    private DefaultVertexFormat() {}

    public static VertexFormat POSITION_COLOR_TEX() {
        return com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR;
    }
}
