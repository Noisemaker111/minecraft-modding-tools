package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;

/** Creates 1.20's GUI drawing context at the current 1.19.4 pose, using the game's immediate buffer source. */
public final class GuiGraphics {
    private GuiGraphics() {}

    public static net.minecraft.client.gui.GuiGraphics at(PoseStack pose) {
        Minecraft client = Minecraft.getInstance();
        net.minecraft.client.gui.GuiGraphics graphics = new net.minecraft.client.gui.GuiGraphics(client, client.renderBuffers().bufferSource());
        graphics.pose().last().pose().set(pose.last().pose());
        graphics.pose().last().normal().set(pose.last().normal());
        return graphics;
    }
}
