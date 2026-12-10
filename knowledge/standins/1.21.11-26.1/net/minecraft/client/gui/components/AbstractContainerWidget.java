package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.network.chat.Component;

/**
 * The 1.21.11 constructor used the old scroll area's six-pixel scrollbar with a 32-pixel
 * minimum thumb, and took the scroll rate from a subclass override. The 26.1 constructor
 * accepts the same default scrollbar settings and still calls the virtual scrollRate method.
 */
public abstract class AbstractContainerWidget extends net.minecraft.client.gui.components.AbstractContainerWidget {

    public AbstractContainerWidget(int x, int y, int width, int height, Component message) {
        super(x, y, width, height, message, AbstractScrollArea.defaultSettings(0));
    }
}
