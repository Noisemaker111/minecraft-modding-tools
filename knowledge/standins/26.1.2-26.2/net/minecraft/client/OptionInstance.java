package mmt.standin.net.minecraft.client;

import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.minecraft.client.OptionInstance.CaptionBasedToString;
import net.minecraft.client.OptionInstance.TooltipSupplier;
import net.minecraft.client.OptionInstance.ValueSet;

/**
 * 26.1.2's option constructors on 26.2. Both releases validate the candidate value in set(T) and notify only when
 * Minecraft is running and the value changes. The 26.1.2 constructors take a Consumer; 26.2 hands that same value
 * to ValueUpdateListener.valueChanged. The shorter constructor still uses the value set's codec.
 *
 * Mirrors OptionInstance's constructor signatures and set(T) in the two releases' client jars.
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
}
