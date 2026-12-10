package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/**
 * 1.19.3's GUI blit depth on 1.19.4. The old GuiComponent kept an integer per instance and passed it to the
 * explicit-depth blit and fillGradient overloads. The new GuiComponent makes the convenience methods static at
 * depth zero and keeps both explicit-depth overloads. Supply the old instance depth to those overloads.
 * Fabric's 1.19.4 update notes describe the move to pose stacks for rendering (https://fabricmc.net/2023/03/01/1194.html).
 */
public final class GuiComponent {

    private static final Map<net.minecraft.client.gui.GuiComponent, Integer> DEPTH = new WeakHashMap<>();

    private GuiComponent() {}

    public static synchronized int getBlitOffset(net.minecraft.client.gui.GuiComponent self) {
        return DEPTH.getOrDefault(Objects.requireNonNull(self), 0);
    }

    public static synchronized void setBlitOffset(net.minecraft.client.gui.GuiComponent self, int depth) {
        DEPTH.put(Objects.requireNonNull(self), depth);
    }

    public static void blit(net.minecraft.client.gui.GuiComponent self, PoseStack pose, int x, int y, int u, int v, int width, int height) {
        net.minecraft.client.gui.GuiComponent.blit(pose, x, y, getBlitOffset(self), (float) u, (float) v, width, height, 256, 256);
    }

    public static void fillGradient(net.minecraft.client.gui.GuiComponent self, PoseStack pose, int left, int top, int right, int bottom, int from, int to) {
        net.minecraft.client.gui.GuiComponent.fillGradient(pose, left, top, right, bottom, from, to, getBlitOffset(self));
    }
}
