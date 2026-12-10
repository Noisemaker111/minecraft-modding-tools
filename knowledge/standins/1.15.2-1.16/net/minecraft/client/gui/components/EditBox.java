package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.TextComponent;

/**
 * 1.15.2 EditBox passes a String label to AbstractWidget. 1.16 retains the dimensions and optional source field
 * and accepts a Component label. EditBox still copies the old value from the source field itself.
 */
public class EditBox extends net.minecraft.client.gui.components.EditBox {

    public EditBox(Font font, int x, int y, int width, int height, String message) {
        super(font, x, y, width, height, new TextComponent(message));
    }

    public EditBox(Font font, int x, int y, int width, int height, net.minecraft.client.gui.components.EditBox source,
            String message) {
        super(font, x, y, width, height, source, new TextComponent(message));
    }

    public static net.minecraft.client.gui.components.EditBox init(Font font, int x, int y, int width, int height,
            String message) {
        return new net.minecraft.client.gui.components.EditBox(font, x, y, width, height, new TextComponent(message));
    }

    public static net.minecraft.client.gui.components.EditBox init(Font font, int x, int y, int width, int height,
            net.minecraft.client.gui.components.EditBox source, String message) {
        return new net.minecraft.client.gui.components.EditBox(font, x, y, width, height, source, new TextComponent(message));
    }
}
