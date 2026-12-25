package mmt.standin.net.minecraft.client.renderer;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.GuiPipeline;

/**
 * 26.3's GUI pipelines of RenderPipelines on 26.4.
 *
 * Read from both releases: 26.4 moved RenderPipelines to renderer.pipeline and dropped these fields; the game draws the GUI
 * through GuiPipeline's constants. Vanilla's own callers name, call for call in the same order, GuiPipeline.DEFAULT where
 * 26.3 named GUI, GuiPipeline.X where it named GUI_X, and the constant of the same name otherwise. Each old field is that
 * constant's pipeline.
 */
public final class RenderPipelines {

    private RenderPipelines() {}

    public static RenderPipeline GUI() {
        return GuiPipeline.DEFAULT.pipeline();
    }

    public static RenderPipeline GUI_INVERT() {
        return GuiPipeline.INVERT.pipeline();
    }

    public static RenderPipeline GUI_TEXT_HIGHLIGHT() {
        return GuiPipeline.TEXT_HIGHLIGHT.pipeline();
    }

    public static RenderPipeline GUI_TEXTURED() {
        return GuiPipeline.TEXTURED.pipeline();
    }

    public static RenderPipeline GUI_TEXTURED_PREMULTIPLIED_ALPHA() {
        return GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA.pipeline();
    }

    public static RenderPipeline GUI_OPAQUE_TEXTURED_BACKGROUND() {
        return GuiPipeline.OPAQUE_TEXTURED_BACKGROUND.pipeline();
    }

    public static RenderPipeline GUI_NAUSEA_OVERLAY() {
        return GuiPipeline.NAUSEA_OVERLAY.pipeline();
    }

    public static RenderPipeline VIGNETTE() {
        return GuiPipeline.VIGNETTE.pipeline();
    }

    public static RenderPipeline CROSSHAIR() {
        return GuiPipeline.CROSSHAIR.pipeline();
    }

    public static RenderPipeline MOJANG_LOGO() {
        return GuiPipeline.MOJANG_LOGO.pipeline();
    }

    public static RenderPipeline GUI_TEXT() {
        return GuiPipeline.TEXT.pipeline();
    }

    public static RenderPipeline GUI_TEXT_GRAYSCALE() {
        return GuiPipeline.TEXT_GRAYSCALE.pipeline();
    }

    public static RenderPipeline END_PORTAL() {
        return GuiPipeline.END_PORTAL.pipeline();
    }
}
