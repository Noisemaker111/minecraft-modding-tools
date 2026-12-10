package mmt.standin.net.minecraft.world.item.component;

import java.util.List;

/**
 * In 1.21.3 custom model data was one integer, with a default of zero. 1.21.4 uses indexed
 * model properties. Use its first float, the numeric channel, as documented in NeoForge's
 * 1.21.4 primer (CC BY 4.0). Empty data reads as zero and writes use the engine's float precision.
 */
public final class CustomModelData {
    private static final net.minecraft.world.item.component.CustomModelData DEFAULT = init(0);

    private CustomModelData() {}

    public static net.minecraft.world.item.component.CustomModelData init(int value) {
        return new net.minecraft.world.item.component.CustomModelData(List.of((float) value),
                List.of(), List.of(), List.of());
    }

    public static net.minecraft.world.item.component.CustomModelData DEFAULT() {
        return DEFAULT;
    }

    public static int value(net.minecraft.world.item.component.CustomModelData self) {
        Float value = self.getFloat(0);
        return value == null ? 0 : value.intValue();
    }
}
