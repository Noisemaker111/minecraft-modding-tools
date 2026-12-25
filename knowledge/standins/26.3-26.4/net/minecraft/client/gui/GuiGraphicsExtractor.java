package mmt.standin.net.minecraft.client.gui;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;

/**
 * 26.3's GuiGraphicsExtractor on 26.4.
 *
 * Read from both releases. 26.3's fill, blit and blitSprite take the RenderPipeline to draw with; 26.4 takes a GuiPipeline,
 * the other parameters unchanged, and the GuiPipeline stand-in gives the one for a pipeline.
 *
 * 26.3's tooltip(..., style, extraSpaceAfterFirstLine) leaves two pixels after the first line when true and there is more
 * than one line. 26.4 takes the number of lines above that gap, leaving none for 0 or for a number that is not less than
 * the number of lines. True is 1 and false is 0.
 */
public final class GuiGraphicsExtractor {

    private GuiGraphicsExtractor() {}

    public static void fill(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, int x0, int a, int b, int c, int d) {
        self.fill(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), x0, a, b, c, d);
    }

    public static void fill(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, TextureSetup textures, int a, int b, int c, int d) {
        self.fill(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), textures, a, b, c, d);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, float c, float d, int e, int f, int g, int h) {
        self.blit(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, float c, float d, int e, int f, int g, int h, int i) {
        self.blit(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h, i);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, float c, float d, int e, int f, int g, int h, int i, int j) {
        self.blit(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h, i, j);
    }

    public static void blit(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, float c, float d, int e, int f, int g, int h, int i, int j, int k) {
        self.blit(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h, i, j, k);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, int c, int d) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, int c, int d, float e) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, int c, int d, int e) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, int c, int d, int e, int f, int g, int h) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, Identifier id, int a, int b, int c, int d, int e, int f, int g, int h, int i) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), id, a, b, c, d, e, f, g, h, i);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, TextureAtlasSprite sprite, int a, int b, int c, int d) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), sprite, a, b, c, d);
    }

    public static void blitSprite(net.minecraft.client.gui.GuiGraphicsExtractor self, RenderPipeline pipeline, TextureAtlasSprite sprite, int a, int b, int c, int d, int e) {
        self.blitSprite(mmt.standin.net.minecraft.client.gui.GuiPipeline.from(pipeline), sprite, a, b, c, d, e);
    }

    public static void tooltip(net.minecraft.client.gui.GuiGraphicsExtractor self, Font font, List lines, int x, int y, ClientTooltipPositioner positioner, Identifier style, boolean extraSpaceAfterFirstLine) {
        self.tooltip(font, lines, x, y, positioner, style, extraSpaceAfterFirstLine ? 1 : 0);
    }
}
