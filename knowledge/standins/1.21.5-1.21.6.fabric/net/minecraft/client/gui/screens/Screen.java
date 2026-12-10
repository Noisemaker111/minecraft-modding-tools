package mmt.standin.net.minecraft.client.gui.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 1.21.5's Screen.renderBlurredBackground() asked its GameRenderer to process the blur immediately.
 * 1.21.6's overload asks the current GUI render state to blur between strata when menu blur is enabled.
 * GameRenderer gives that same state to the frame's GuiGraphics. The blur request touches only the shared state,
 * so a graphics instance with the same state needs neither the original pose nor its scissor stack.
 * This bridge uses a Fabric access widener for the screen and renderer members it reads.
 * See the Screen changes in https://github.com/neoforged/.github/blob/main/primers/1.21.6/index.md.
 */
public final class Screen {

    private Screen() {}

    public static void renderBlurredBackground(net.minecraft.client.gui.screens.Screen self) {
        Minecraft game = self.minecraft;
        self.renderBlurredBackground(new GuiGraphics(game, game.gameRenderer.guiRenderState));
    }
}
