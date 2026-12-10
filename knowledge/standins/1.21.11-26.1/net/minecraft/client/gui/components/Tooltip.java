package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.network.chat.Component;

/**
 * In 1.21.11 Tooltip.create(message, narration) calls the two-argument constructor.
 * In 26.1 that factory still preserves both values and supplies the empty component and default style.
 */
public final class Tooltip {

    private Tooltip() {}

    public static net.minecraft.client.gui.components.Tooltip init(Component message, Component narration) {
        return net.minecraft.client.gui.components.Tooltip.create(message, narration);
    }
}
