package mmt.standin.net.minecraft.client;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;

/**
 * 1.18.2's client option factories on 1.19.
 *
 * The old CycleOption made its CycleButton from the supplied value list, display function and current option value,
 * then called the setter and saved the options on a change. Vanilla's 1.19 option widgets still use CycleButton; its
 * tooltip callback moved to OptionInstance.TooltipSupplier and the same builder can supply the old widget.
 */
public class CycleOption<T> extends Option {

    private final Function<Options, T> getter;
    private final CycleOption$OptionSetter<T> setter;
    private final Supplier<CycleButton.Builder> buttons;
    private Function<Minecraft, OptionInstance.TooltipSupplier> tooltip = minecraft -> value -> List.of();

    private CycleOption(String key, Function<Options, T> getter, CycleOption$OptionSetter<T> setter,
                        Supplier<CycleButton.Builder> buttons) {
        super(key);
        this.getter = getter;
        this.setter = setter;
        this.buttons = buttons;
    }

    public static <T> CycleOption<T> create(String key, List<T> values, Function<T, Component> label,
                                           Function<Options, T> getter, CycleOption$OptionSetter<T> setter) {
        return create(key, () -> values, label, getter, setter);
    }

    public static <T> CycleOption<T> create(String key, Supplier<List<T>> values, Function<T, Component> label,
                                           Function<Options, T> getter, CycleOption$OptionSetter<T> setter) {
        return new CycleOption<>(key, getter, setter, () -> CycleButton.builder(label).withValues(values.get()));
    }

    public static <T> CycleOption<T> create(String key, List<T> values, List<T> alternatives, BooleanSupplier alternate,
                                           Function<T, Component> label, Function<Options, T> getter,
                                           CycleOption$OptionSetter<T> setter) {
        return new CycleOption<>(key, getter, setter,
            () -> CycleButton.builder(label).withValues(alternate, values, alternatives));
    }

    public static <T> CycleOption<T> create(String key, T[] values, Function<T, Component> label,
                                           Function<Options, T> getter, CycleOption$OptionSetter<T> setter) {
        return new CycleOption<>(key, getter, setter, () -> CycleButton.builder(label).withValues(values));
    }

    public static CycleOption<Boolean> createBinaryOption(String key, Component on, Component off,
                                                           Function<Options, Boolean> getter, CycleOption$OptionSetter<Boolean> setter) {
        return new CycleOption<>(key, getter, setter, () -> CycleButton.booleanBuilder(on, off));
    }

    public static CycleOption<Boolean> createOnOff(String key, Function<Options, Boolean> getter,
                                                    CycleOption$OptionSetter<Boolean> setter) {
        return new CycleOption<>(key, getter, setter, CycleButton::onOffBuilder);
    }

    public static CycleOption<Boolean> createOnOff(String key, Component description, Function<Options, Boolean> getter,
                                                    CycleOption$OptionSetter<Boolean> setter) {
        return createOnOff(key, getter, setter).setTooltip(minecraft -> {
            List lines = minecraft.font.split(description, 200);
            return value -> lines;
        });
    }

    public CycleOption<T> setTooltip(Function<Minecraft, OptionInstance.TooltipSupplier> tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    @Override
    @SuppressWarnings("unchecked")
    public AbstractWidget createButton(Options options, int x, int y, int width) {
        return buttons.get().withTooltip(tooltip.apply(Minecraft.getInstance())).withInitialValue(getter.apply(options))
            .create(x, y, width, 20, getCaption(), (button, value) -> {
                setter.accept(options, this, (T) value);
                options.save();
            });
    }
}
