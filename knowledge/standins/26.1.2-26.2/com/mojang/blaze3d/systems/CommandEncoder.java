package mmt.standin.com.mojang.blaze3d.systems;

import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.util.ARGB;

/**
 * 26.1.2's texture clears on 26.2. The old GlCommandEncoder unpacked each color with ARGB.redFloat,
 * greenFloat, blueFloat and alphaFloat. The new clear methods take those components as a Vector4fc.
 * 26.2's ARGB.vector4fFromARGB32 produces the same red, green, blue and alpha values in order.
 */
public final class CommandEncoder {

    private CommandEncoder() {}

    public static void clearColorTexture(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture texture, int color) {
        self.clearColorTexture(texture, ARGB.vector4fFromARGB32(color));
    }

    public static void clearColorAndDepthTextures(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture colorTexture,
            int color, GpuTexture depthTexture, double depth) {
        self.clearColorAndDepthTextures(colorTexture, ARGB.vector4fFromARGB32(color), depthTexture, depth);
    }

    public static void clearColorAndDepthTextures(com.mojang.blaze3d.systems.CommandEncoder self, GpuTexture colorTexture,
            int color, GpuTexture depthTexture, double depth, int x, int y, int width, int height) {
        self.clearColorAndDepthTextures(colorTexture, ARGB.vector4fFromARGB32(color), depthTexture, depth,
            x, y, width, height);
    }
}
