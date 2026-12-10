package mmt.standin.net.minecraft.client.gui.components;

import java.util.Optional;
import net.minecraft.network.chat.Component;

/**
 * In 1.21.11 Tooltip.create(message, narration) calls the two-argument constructor.
 * In 26.1 that factory still preserves both values and supplies an empty image and a null style.
 * Use the same defaults for subclasses that opened the 1.21.11 constructor.
 */
public class Tooltip extends net.minecraft.client.gui.components.Tooltip {

    public Tooltip(Component message, Component narration) {
        super(message, narration, Optional.empty(), null);
    }

    public static net.minecraft.client.gui.components.Tooltip init(Component message, Component narration) {
        return net.minecraft.client.gui.components.Tooltip.create(message, narration);
    }
}
