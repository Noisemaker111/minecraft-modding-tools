package mmt.standin.net.minecraft.util;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * 1.20.4's codec factories on DFU 7. DFU supplies the lazy codec factory in 1.20.5. The old strict optional field
 * propagated the inner codec's error and partial result. DFU 7's default optional field also adds an empty partial
 * to failures without one. Preserve the old result so callers that accept partial data still see the failure.
 */
public final class ExtraCodecs {

    private ExtraCodecs() {}

    public static MapCodec strictOptionalField(Codec codec, String name) {
        return new StrictField(name, codec);
    }

    public static MapCodec strictOptionalField(Codec codec, String name, Object defaultValue) {
        return strictOptionalField(codec, name).xmap(value -> ((Optional) value).orElse(defaultValue),
            value -> Objects.equals(value, defaultValue) ? Optional.empty() : Optional.of(value));
    }

    public static Codec lazyInitializedCodec(Supplier supplier) {
        return Codec.lazyInitialized(supplier);
    }

    private static final class StrictField extends MapCodec {

        private final String name;
        private final Codec codec;

        private StrictField(String name, Codec codec) {
            this.name = name;
            this.codec = codec;
        }

        @Override
        public DataResult decode(DynamicOps ops, MapLike input) {
            Object value = input.get(name);
            return value == null ? DataResult.success(Optional.empty()) : codec.parse(ops, value).map(Optional::of);
        }

        @Override
        public RecordBuilder encode(Object value, DynamicOps ops, RecordBuilder output) {
            Optional field = (Optional) value;
            return field.isPresent() ? output.add(name, codec.encodeStart(ops, field.get())) : output;
        }

        @Override
        public Stream keys(DynamicOps ops) {
            return Stream.of(ops.createString(name));
        }
    }
}
