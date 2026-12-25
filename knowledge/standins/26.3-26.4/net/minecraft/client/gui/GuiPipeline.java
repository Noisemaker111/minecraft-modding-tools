package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * The GuiPipeline 26.4 wants where 26.3 passed or returned a RenderPipeline.
 *
 * Read from both releases. 26.3's fill, blit and blitSprite take the RenderPipeline to draw with, and
 * GuiElementRenderState.pipeline() returns one; 26.4 uses a GuiPipeline for both. A GuiPipeline holds a pipeline
 * (pipeline()) and a sort key handed out as it is made, and GuiPipeline.of(Supplier) makes one for any pipeline. So one
 * of the game's GUI pipelines is the game's own GuiPipeline, and any other (a mod's) gets one GuiPipeline, kept, so its
 * sort key is the same from frame to frame.
 */
public final class GuiPipeline {

    private GuiPipeline() {}

    private static final Map OWN = new IdentityHashMap();

    public static synchronized net.minecraft.client.gui.GuiPipeline from(RenderPipeline pipeline) {
        net.minecraft.client.gui.GuiPipeline known = (net.minecraft.client.gui.GuiPipeline) OWN.get(pipeline);
        if (known != null) return known;
        for (net.minecraft.client.gui.GuiPipeline vanilla : new net.minecraft.client.gui.GuiPipeline[] {
            net.minecraft.client.gui.GuiPipeline.DEFAULT, net.minecraft.client.gui.GuiPipeline.INVERT, net.minecraft.client.gui.GuiPipeline.TEXT_HIGHLIGHT,
            net.minecraft.client.gui.GuiPipeline.TEXTURED, net.minecraft.client.gui.GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA,
            net.minecraft.client.gui.GuiPipeline.OPAQUE_TEXTURED_BACKGROUND, net.minecraft.client.gui.GuiPipeline.NAUSEA_OVERLAY,
            net.minecraft.client.gui.GuiPipeline.VIGNETTE, net.minecraft.client.gui.GuiPipeline.CROSSHAIR, net.minecraft.client.gui.GuiPipeline.MOJANG_LOGO,
            net.minecraft.client.gui.GuiPipeline.TEXT, net.minecraft.client.gui.GuiPipeline.TEXT_GRAYSCALE, net.minecraft.client.gui.GuiPipeline.END_PORTAL }) {
            if (vanilla.pipeline() == pipeline) {
                known = vanilla;
                break;
            }
        }
        if (known == null) known = net.minecraft.client.gui.GuiPipeline.of(() -> pipeline);
        OWN.put(pipeline, known);
        return known;
    }
}
