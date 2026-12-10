package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.network.chat.TextComponent;

/** The 1.15.2 Checkbox constructor takes a String label, which becomes a Component in 1.16. */
public class Checkbox extends net.minecraft.client.gui.components.Checkbox {

    public Checkbox(int x, int y, int width, int height, String message, boolean selected) {
        super(x, y, width, height, new TextComponent(message), selected);
    }

    public static net.minecraft.client.gui.components.Checkbox init(int x, int y, int width, int height, String message,
            boolean selected) {
        return new net.minecraft.client.gui.components.Checkbox(x, y, width, height, new TextComponent(message), selected);
    }
}
