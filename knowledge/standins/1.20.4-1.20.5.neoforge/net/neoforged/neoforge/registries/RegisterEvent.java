package mmt.standin.net.neoforged.neoforge.registries;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.Encoder;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.RegisterEvent.RegisterHelper;

/**
 * NeoForge 20.4's RegisterEvent on 20.5. Both RegisterEvent overloads keep their erased signatures. The six vanilla
 * registries below stored Codec in 1.20.4 and store MapCodec in 1.20.5, as declared in each game's BuiltInRegistries.
 * Convert only values entering those registries, while the loader still controls when it invokes the supplier or
 * consumer. A codec from MapCodec.codec() keeps the original map. DFU 6 dispatch stored a plain codec under "value",
 * using the codec itself in the dispatcher's compressed value slot (KeyDispatchCodec in both DFU releases).
 */
public final class RegisterEvent {

    private static final Set<ResourceKey> MAP_CODECS = Set.of(Registries.BIOME_SOURCE, Registries.CHUNK_GENERATOR,
        Registries.MATERIAL_CONDITION, Registries.MATERIAL_RULE, Registries.DENSITY_FUNCTION_TYPE, Registries.POOL_ALIAS_BINDING);

    private RegisterEvent() {}

    public static void register(net.neoforged.neoforge.registries.RegisterEvent self, ResourceKey key, ResourceLocation id, Supplier value) {
        Supplier supplier = usesMaps(key) ? () -> mapCodec(value.get()) : value;
        self.register(key, id, supplier);
    }

    public static void register(net.neoforged.neoforge.registries.RegisterEvent self, ResourceKey key, Consumer registers) {
        if (!usesMaps(key)) {
            self.register(key, registers);
            return;
        }
        self.register(key, raw -> {
            RegisterHelper helper = (RegisterHelper) raw;
            RegisterHelper legacy = (id, value) -> helper.register(id, mapCodec(value));
            registers.accept(legacy);
        });
    }

    private static boolean usesMaps(ResourceKey key) {
        return key != null && MAP_CODECS.contains(key);
    }

    private static Object mapCodec(Object value) {
        if (value instanceof MapCodec.MapCodecCodec wrapper) {
            return wrapper.codec();
        }
        return value instanceof Codec codec ? new ValueField(codec) : value;
    }

    private static final class ValueField extends MapCodec {

        private final Codec value;
        private final MapCodec field;

        private ValueField(Codec value) {
            this.value = value;
            this.field = value.fieldOf("value");
        }

        @Override
        public DataResult decode(DynamicOps ops, MapLike input) {
            return field.decode(ops, input);
        }

        @Override
        public RecordBuilder encode(Object input, DynamicOps ops, RecordBuilder output) {
            return field.encode(input, ops, output);
        }

        @Override
        public Stream keys(DynamicOps ops) {
            return field.keys(ops);
        }

        @Override
        public Encoder encoder() {
            return value;
        }

        @Override
        public Decoder decoder() {
            return value;
        }
    }
}
