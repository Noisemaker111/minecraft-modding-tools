package mmt.standin.net.minecraft.client;

import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.minecraft.client.OptionInstance.CaptionBasedToString;
import net.minecraft.client.OptionInstance.TooltipSupplier;
import net.minecraft.client.OptionInstance.ValueSet;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;

/**
 * 26.1.2's option listeners on 26.2. Both releases validate the candidate value in set(T) and notify only when
 * Minecraft is running and the value changes. The 26.1.2 constructors take a Consumer; 26.2 hands that same value
 * to ValueUpdateListener.valueChanged. The shorter constructor still uses the value set's codec.
 *
 * The boolean factories and button builder also pass the value alone. The 26.2 NeoForge primer lists the
 * constructor, createBoolean, and createButton changing from Consumer to ValueUpdateListener
 * (https://github.com/neoforged/.github/blob/main/primers/26.2/index.md, CC BY 4.0).
 */
public final class OptionInstance {

    private OptionInstance() {}

    public static net.minecraft.client.OptionInstance init(String caption, TooltipSupplier tooltip,
            CaptionBasedToString valueText, ValueSet values, Object initialValue, Consumer listener) {
        return new net.minecraft.client.OptionInstance(caption, tooltip, valueText, values, initialValue,
            value -> listener.accept(value));
    }

    public static net.minecraft.client.OptionInstance init(String caption, TooltipSupplier tooltip,
            CaptionBasedToString valueText, ValueSet values, Codec codec, Object initialValue, Consumer listener) {
        return new net.minecraft.client.OptionInstance(caption, tooltip, valueText, values, codec, initialValue,
            value -> listener.accept(value));
    }

    public static net.minecraft.client.OptionInstance createBoolean(String caption, boolean initialValue, Consumer listener) {
        return net.minecraft.client.OptionInstance.createBoolean(caption, initialValue, value -> listener.accept(value));
    }

    public static net.minecraft.client.OptionInstance createBoolean(String caption, TooltipSupplier tooltip,
            boolean initialValue, Consumer listener) {
        return net.minecraft.client.OptionInstance.createBoolean(caption, tooltip, initialValue, value -> listener.accept(value));
    }

    public static net.minecraft.client.OptionInstance createBoolean(String caption, TooltipSupplier tooltip,
            CaptionBasedToString valueText, boolean initialValue, Consumer listener) {
        return net.minecraft.client.OptionInstance.createBoolean(caption, tooltip, valueText, initialValue,
            value -> listener.accept(value));
    }

    public static AbstractWidget createButton(net.minecraft.client.OptionInstance self, Options options,
            int x, int y, int width, Consumer listener) {
        return self.createButton(options, x, y, width, value -> listener.accept(value));
    }
}
