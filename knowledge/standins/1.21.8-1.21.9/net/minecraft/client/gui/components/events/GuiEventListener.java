package mmt.standin.net.minecraft.client.gui.components.events;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * 1.21.8's GuiEventListener input calls on 1.21.9.
 *
 * In 1.21.8 KeyboardHandler dispatched the key, scan code, and modifiers and a typed UTF-16 char. MouseHandler
 * dispatched the coordinates and button. In 1.21.9 the handlers pass those values in event records. A direct legacy
 * mouse call represents one click. It carries no modifier snapshot, so read GLFW's modifier keys from the window,
 * including both control and super so InputWithModifiers can pick the platform's shortcut modifier itself.
 *
 * NeoForge's 1.21.9 primer (https://github.com/neoforged/.github/blob/main/primers/1.21.9/index.md)
 * describes these under "Behaviors - Event Listeners": the mouse and keyboard methods now take event records.
 */
public final class GuiEventListener {

    private GuiEventListener() {}

    public static boolean keyPressed(net.minecraft.client.gui.components.events.GuiEventListener self, int key, int scancode, int modifiers) {
        return self.keyPressed(new KeyEvent(key, scancode, modifiers));
    }

    public static boolean keyReleased(net.minecraft.client.gui.components.events.GuiEventListener self, int key, int scancode, int modifiers) {
        return self.keyReleased(new KeyEvent(key, scancode, modifiers));
    }

    public static boolean charTyped(net.minecraft.client.gui.components.events.GuiEventListener self, char character, int modifiers) {
        return self.charTyped(new CharacterEvent(character, modifiers));
    }

    public static boolean mouseClicked(net.minecraft.client.gui.components.events.GuiEventListener self, double x, double y, int button) {
        return self.mouseClicked(mouseEvent(x, y, button), false);
    }

    public static boolean mouseReleased(net.minecraft.client.gui.components.events.GuiEventListener self, double x, double y, int button) {
        return self.mouseReleased(mouseEvent(x, y, button));
    }

    public static boolean mouseDragged(net.minecraft.client.gui.components.events.GuiEventListener self, double x, double y, int button, double dx, double dy) {
        return self.mouseDragged(mouseEvent(x, y, button), dx, dy);
    }

    private static MouseButtonEvent mouseEvent(double x, double y, int button) {
        Window window = Minecraft.getInstance().getWindow();
        int modifiers = modifier(window, InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT, 0x0001)
            | modifier(window, InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL, 0x0002)
            | modifier(window, InputConstants.KEY_LALT, InputConstants.KEY_RALT, 0x0004)
            | modifier(window, InputConstants.KEY_LSUPER, InputConstants.KEY_RSUPER, 0x0008);
        return new MouseButtonEvent(x, y, new MouseButtonInfo(button, modifiers));
    }

    private static int modifier(Window window, int left, int right, int mask) {
        return InputConstants.isKeyDown(window, left) || InputConstants.isKeyDown(window, right) ? mask : 0;
    }
}
