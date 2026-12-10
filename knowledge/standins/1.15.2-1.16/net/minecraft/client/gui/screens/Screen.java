package mmt.standin.net.minecraft.client.gui.screens;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.FormattedText;

/**
 * 1.15.2 Screen draws against the current model-view matrix. 1.16 multiplies a pose into that same matrix and
 * accepts FormattedText for tooltips. A literal FormattedText retains the input's inline legacy formatting codes.
 */
public final class Screen {

    private Screen() {}

    public static void render(net.minecraft.client.gui.screens.Screen self, int mouseX, int mouseY, float partialTick) {
        self.render(new PoseStack(), mouseX, mouseY, partialTick);
    }

    public static void renderBackground(net.minecraft.client.gui.screens.Screen self) {
        self.renderBackground(new PoseStack());
    }

    public static void renderBackground(net.minecraft.client.gui.screens.Screen self, int tint) {
        self.renderBackground(new PoseStack(), tint);
    }

    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, String line, int x, int y) {
        self.renderTooltip(new PoseStack(), FormattedText.of(line), x, y);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void renderTooltip(net.minecraft.client.gui.screens.Screen self, List lines, int x, int y) {
        List tooltip = new ArrayList(lines.size());
        for (Object line : lines) {
            // getTooltipFromItem keeps its erased signature and already gives Components in 1.16.
            tooltip.add(line instanceof FormattedText ? line : FormattedText.of((String) line));
        }
        self.renderTooltip(new PoseStack(), tooltip, x, y);
    }
}
