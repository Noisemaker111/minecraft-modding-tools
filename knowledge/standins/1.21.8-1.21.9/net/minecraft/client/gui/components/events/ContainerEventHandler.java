package mmt.standin.net.minecraft.client.gui.components.events;

/**
 * 1.21.8's ContainerEventHandler declares its own input methods. In 1.21.9 it still dispatches events
 * to the child under the cursor or the focused child, with the event records described in GuiEventListener.
 */
public final class ContainerEventHandler {

    private ContainerEventHandler() {}

    public static boolean keyPressed(net.minecraft.client.gui.components.events.ContainerEventHandler self, int key, int scancode, int modifiers) {
        return GuiEventListener.keyPressed(self, key, scancode, modifiers);
    }

    public static boolean keyReleased(net.minecraft.client.gui.components.events.ContainerEventHandler self, int key, int scancode, int modifiers) {
        return GuiEventListener.keyReleased(self, key, scancode, modifiers);
    }

    public static boolean charTyped(net.minecraft.client.gui.components.events.ContainerEventHandler self, char character, int modifiers) {
        return GuiEventListener.charTyped(self, character, modifiers);
    }

    public static boolean mouseClicked(net.minecraft.client.gui.components.events.ContainerEventHandler self, double x, double y, int button) {
        return GuiEventListener.mouseClicked(self, x, y, button);
    }

    public static boolean mouseReleased(net.minecraft.client.gui.components.events.ContainerEventHandler self, double x, double y, int button) {
        return GuiEventListener.mouseReleased(self, x, y, button);
    }

    public static boolean mouseDragged(net.minecraft.client.gui.components.events.ContainerEventHandler self, double x, double y, int button, double dx, double dy) {
        return GuiEventListener.mouseDragged(self, x, y, button, dx, dy);
    }
}
