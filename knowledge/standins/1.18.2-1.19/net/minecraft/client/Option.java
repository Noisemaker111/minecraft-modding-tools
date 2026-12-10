package mmt.standin.net.minecraft.client;

import java.util.function.Function;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;

/**
 * The 1.18.2 base class for client option widgets on 1.19. Vanilla moved its settings into per-client
 * OptionInstances; the old option constants read and update those same instances.
 */
public abstract class Option {

    public static final CycleOption<Boolean> ENABLE_VSYNC = setting("options.vsync", Options::enableVsync);
    public static final CycleOption<Boolean> FORCE_UNICODE_FONT = setting("options.forceUnicodeFont", Options::forceUnicodeFont);
    public static final CycleOption<Boolean> USE_FULLSCREEN = setting("options.fullscreen", Options::fullscreen);

    private final Component caption;

    public Option(String key) {
        caption = Component.translatable(key);
    }

    public abstract AbstractWidget createButton(Options options, int x, int y, int width);

    protected Component getCaption() {
        return caption;
    }

    protected Component genericValueLabel(Component value) {
        return Component.translatable("options.generic_value", caption, value);
    }

    protected Component genericValueLabel(int value) {
        return genericValueLabel(Component.literal(Integer.toString(value)));
    }

    private static CycleOption<Boolean> setting(String key, Function<Options, OptionInstance> access) {
        return CycleOption.createOnOff(key, options -> (Boolean) access.apply(options).get(),
            (options, option, value) -> access.apply(options).set(value));
    }
}
