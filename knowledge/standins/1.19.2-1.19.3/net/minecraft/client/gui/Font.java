package mmt.standin.net.minecraft.client.gui;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

/**
 * 1.19.2's widened Font.renderText calls on 1.19.3. The game still draws one pass and returns its end position,
 * with the same parameters apart from the JOML matrix. The port opens the new private method for the caller.
 * Fabric's 1.19.3 update notes document the rendering math move to JOML (https://fabricmc.net/2022/11/24/1193.html).
 */
public final class Font {

    private Font() {}

    public static float renderText(net.minecraft.client.gui.Font self, String text, float x, float y, int color,
            boolean shadow, Matrix4f matrix, MultiBufferSource buffer, boolean seeThrough, int backgroundColor, int light) {
        return self.renderText(text, x, y, color, shadow, matrix, buffer, seeThrough, backgroundColor, light);
    }

    public static float renderText(net.minecraft.client.gui.Font self, FormattedCharSequence text, float x, float y, int color,
            boolean shadow, Matrix4f matrix, MultiBufferSource buffer, boolean seeThrough, int backgroundColor, int light) {
        return self.renderText(text, x, y, color, shadow, matrix, buffer, seeThrough, backgroundColor, light);
    }
}
