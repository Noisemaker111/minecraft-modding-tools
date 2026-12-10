package mmt.standin.net.minecraft.client;

import java.util.function.IntFunction;
import java.util.function.ToIntFunction;
import net.minecraft.client.OptionInstance;

/**
 * 1.21.10's IntRangeBase.xmap had no next/previous actions on the mapped slider value set. 1.21.11 added a discrete
 * flag to xmap and disables those actions when it is false. The mapped codec and slider conversions still use the
 * supplied functions.
 */
public final class OptionInstance$IntRangeBase {

    private OptionInstance$IntRangeBase() {}

    public static OptionInstance.SliderableValueSet xmap(OptionInstance.IntRangeBase self, IntFunction to, ToIntFunction from) {
        return self.xmap(to, from, false);
    }
}
