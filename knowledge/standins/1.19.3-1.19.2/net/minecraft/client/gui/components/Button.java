package mmt.standin.net.minecraft.client.gui.components;

import net.minecraft.network.chat.Component;

/**
 * 1.19.3's Button.builder(message, onPress) and Button.DEFAULT_NARRATION on 1.19.2.
 *
 * Read from both releases: 1.19.3's builder() is new Button.Builder(message, onPress) (Button$Builder here);
 * DEFAULT_NARRATION hands back the default narration it is given, which is the narration every 1.19.2 button makes.
 */
public final class Button {

    private Button() {}

    private static final Button$CreateNarration DEFAULT = fallback -> (net.minecraft.network.chat.MutableComponent) fallback.get();

    public static Button$Builder builder(Component message, net.minecraft.client.gui.components.Button.OnPress onPress) {
        return new Button$Builder(message, onPress);
    }

    public static Button$CreateNarration DEFAULT_NARRATION() {
        return DEFAULT;
    }
}
