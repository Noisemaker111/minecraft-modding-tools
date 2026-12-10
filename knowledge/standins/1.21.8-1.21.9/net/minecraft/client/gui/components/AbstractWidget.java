package mmt.standin.net.minecraft.client.gui.components;

import mmt.standin.net.minecraft.client.gui.components.events.GuiEventListener;

/**
 * Both versions of AbstractWidget dispatch clicks, releases and drags to their widget callbacks.
 * 1.21.9 takes a MouseButtonEvent for each, as described in the GuiEventListener stand-in.
 */
public final class AbstractWidget {

    private AbstractWidget() {}

    public static boolean mouseClicked(net.minecraft.client.gui.components.AbstractWidget self, double x, double y, int button) {
        return GuiEventListener.mouseClicked(self, x, y, button);
    }

    public static boolean mouseReleased(net.minecraft.client.gui.components.AbstractWidget self, double x, double y, int button) {
        return GuiEventListener.mouseReleased(self, x, y, button);
    }

    public static boolean mouseDragged(net.minecraft.client.gui.components.AbstractWidget self, double x, double y, int button, double dx, double dy) {
        return GuiEventListener.mouseDragged(self, x, y, button, dx, dy);
    }
}
