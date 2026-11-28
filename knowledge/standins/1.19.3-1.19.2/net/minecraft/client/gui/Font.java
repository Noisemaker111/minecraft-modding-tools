package mmt.standin.net.minecraft.client.gui;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * 1.19.3's Font.drawInBatch and drawInBatch8xOutline, which take a JOML Matrix4f, on 1.19.2's, which take a
 * com.mojang.math.Matrix4f.
 *
 * Read from both releases: the same five methods with the same arguments but the matrix's type. The JOML matrix
 * becomes 1.19.2's with the same entries (JOML names its fields column then row, 1.19.2 row then column) and 1.19.2's
 * method draws.
 *
 * Agrees with Fabric's 1.19.3 post (https://fabricmc.net/2022/11/24/1193.html): "Mojang has started using the JOML
 * library for rendering-related math. `Vec3f` is now replaced with JOML `Vector3f`."
 */
public final class Font {

    private Font() {}

    public static int drawInBatch(net.minecraft.client.gui.Font self, String text, float x, float y, int color, boolean shadow, org.joml.Matrix4f matrix, MultiBufferSource buffers, boolean seeThrough, int background, int light) {
        return self.drawInBatch(text, x, y, color, shadow, old(matrix), buffers, seeThrough, background, light);
    }

    public static int drawInBatch(net.minecraft.client.gui.Font self, String text, float x, float y, int color, boolean shadow, org.joml.Matrix4f matrix, MultiBufferSource buffers, boolean seeThrough, int background, int light, boolean bidirectional) {
        return self.drawInBatch(text, x, y, color, shadow, old(matrix), buffers, seeThrough, background, light, bidirectional);
    }

    public static int drawInBatch(net.minecraft.client.gui.Font self, Component text, float x, float y, int color, boolean shadow, org.joml.Matrix4f matrix, MultiBufferSource buffers, boolean seeThrough, int background, int light) {
        return self.drawInBatch(text, x, y, color, shadow, old(matrix), buffers, seeThrough, background, light);
    }

    public static int drawInBatch(net.minecraft.client.gui.Font self, FormattedCharSequence text, float x, float y, int color, boolean shadow, org.joml.Matrix4f matrix, MultiBufferSource buffers, boolean seeThrough, int background, int light) {
        return self.drawInBatch(text, x, y, color, shadow, old(matrix), buffers, seeThrough, background, light);
    }

    public static void drawInBatch8xOutline(net.minecraft.client.gui.Font self, FormattedCharSequence text, float x, float y, int color, int outline, org.joml.Matrix4f matrix, MultiBufferSource buffers, int light) {
        self.drawInBatch8xOutline(text, x, y, color, outline, old(matrix), buffers, light);
    }

    private static com.mojang.math.Matrix4f old(org.joml.Matrix4f m) {
        com.mojang.math.Matrix4f old = new com.mojang.math.Matrix4f();
        old.m00 = m.m00();
        old.m01 = m.m10();
        old.m02 = m.m20();
        old.m03 = m.m30();
        old.m10 = m.m01();
        old.m11 = m.m11();
        old.m12 = m.m21();
        old.m13 = m.m31();
        old.m20 = m.m02();
        old.m21 = m.m12();
        old.m22 = m.m22();
        old.m23 = m.m32();
        old.m30 = m.m03();
        old.m31 = m.m13();
        old.m32 = m.m23();
        old.m33 = m.m33();
        return old;
    }
}
