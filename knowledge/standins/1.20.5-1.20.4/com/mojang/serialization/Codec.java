package mmt.standin.com.mojang.serialization;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DataFixerUpper 7.0.14's Codec additions (1.20.5's) on 6.0.8 (1.20.4's), for a port back.
 *
 * Read from both libraries' files: 7.0 made optionalFieldOf strict (a field that fails to parse fails the record) and
 * kept the old behaviour as lenientOptionalFieldOf (a field that fails to parse reads as absent). 6.0's
 * optionalFieldOf is that lenient field (OptionalFieldCodec.decode: an unparsable value gives Optional.empty()), so each
 * lenientOptionalFieldOf is 6.0's optionalFieldOf of the same arguments. withAlternative, lazyInitialized and validate
 * are 7.0's own bodies on 6.0's either, xmap and flatXmap: either(primary, alternative) unwrapped, encoding with the
 * primary; a codec that asks the supplier once, on first use (7.0's RecursiveCodec memoizes it); flatXmap(checker, checker).
 * The game's primer does not cover DataFixerUpper; this is from the two libraries' code alone.
 */
public final class Codec {

    private Codec() {}

    public static com.mojang.serialization.MapCodec lenientOptionalFieldOf(com.mojang.serialization.Codec self, String name) {
        return self.optionalFieldOf(name);
    }

    public static com.mojang.serialization.MapCodec lenientOptionalFieldOf(com.mojang.serialization.Codec self, String name, Object defaultValue) {
        return self.optionalFieldOf(name, defaultValue);
    }

    public static com.mojang.serialization.MapCodec lenientOptionalFieldOf(com.mojang.serialization.Codec self, String name, Object defaultValue, com.mojang.serialization.Lifecycle lifecycleOfDefault) {
        return self.optionalFieldOf(name, defaultValue, lifecycleOfDefault);
    }

    public static com.mojang.serialization.MapCodec lenientOptionalFieldOf(com.mojang.serialization.Codec self, String name, com.mojang.serialization.Lifecycle fieldLifecycle, Object defaultValue, com.mojang.serialization.Lifecycle lifecycleOfDefault) {
        return self.optionalFieldOf(name, fieldLifecycle, defaultValue, lifecycleOfDefault);
    }

    public static com.mojang.serialization.Codec withAlternative(com.mojang.serialization.Codec primary, com.mojang.serialization.Codec alternative) {
        return com.mojang.serialization.Codec.either(primary, alternative).xmap((Function) either -> ((com.mojang.datafixers.util.Either) either).map(Function.identity(), Function.identity()), (Function) com.mojang.datafixers.util.Either::left);
    }

    public static com.mojang.serialization.Codec withAlternative(com.mojang.serialization.Codec primary, com.mojang.serialization.Codec alternative, Function converter) {
        return com.mojang.serialization.Codec.either(primary, alternative).xmap((Function) either -> ((com.mojang.datafixers.util.Either) either).map(Function.identity(), converter), (Function) com.mojang.datafixers.util.Either::left);
    }

    public static com.mojang.serialization.Codec lazyInitialized(Supplier delegate) {
        return new Lazy(delegate);
    }

    public static com.mojang.serialization.Codec validate(com.mojang.serialization.Codec self, Function checker) {
        return self.flatXmap(checker, checker);
    }

    // 7.0's dispatch, dispatchStable, dispatchMap and partialDispatch take a function giving each type's MapCodec; 6.0's,
    // of the same erased signature, take one giving a Codec and fail casting a MapCodec to Codec on first use. 6.0's
    // KeyDispatchCodec writes a MapCodec.codec() (MapCodecCodec) inline beside the type key, as 7.0 writes its MapCodec,
    // so each answer hands 6.0 the function with each MapCodec made a codec that way.

    public static com.mojang.serialization.Codec dispatch(com.mojang.serialization.Codec self, Function type, Function codec) {
        return self.dispatch(type, inlined(codec));
    }

    public static com.mojang.serialization.Codec dispatch(com.mojang.serialization.Codec self, String typeKey, Function type, Function codec) {
        return self.dispatch(typeKey, type, inlined(codec));
    }

    public static com.mojang.serialization.Codec dispatchStable(com.mojang.serialization.Codec self, Function type, Function codec) {
        return self.dispatchStable(type, inlined(codec));
    }

    public static com.mojang.serialization.MapCodec dispatchMap(com.mojang.serialization.Codec self, Function type, Function codec) {
        return self.dispatchMap(type, inlined(codec));
    }

    public static com.mojang.serialization.MapCodec dispatchMap(com.mojang.serialization.Codec self, String typeKey, Function type, Function codec) {
        return self.dispatchMap(typeKey, type, inlined(codec));
    }

    public static com.mojang.serialization.Codec partialDispatch(com.mojang.serialization.Codec self, String typeKey, Function type, Function codec) {
        return self.partialDispatch(typeKey, type, (Function) value -> ((com.mojang.serialization.DataResult) codec.apply(value)).map(Codec::asCodec));
    }

    private static Function inlined(Function codec) {
        return (Function) value -> asCodec(codec.apply(value));
    }

    private static Object asCodec(Object codec) {
        return codec instanceof com.mojang.serialization.MapCodec map ? map.codec() : codec;
    }

    /** 7.0's RecursiveCodec as lazyInitialized uses it: a nested class, so its methods answer no member of the old class. */
    public static final class Lazy implements com.mojang.serialization.Codec {

        private final Supplier delegate;
        private com.mojang.serialization.Codec codec;

        Lazy(Supplier delegate) {
            this.delegate = delegate;
        }

        private synchronized com.mojang.serialization.Codec codec() {
            if (this.codec == null) {
                this.codec = (com.mojang.serialization.Codec) this.delegate.get();
            }
            return this.codec;
        }

        @Override
        public com.mojang.serialization.DataResult decode(com.mojang.serialization.DynamicOps ops, Object input) {
            return this.codec().decode(ops, input);
        }

        @Override
        public com.mojang.serialization.DataResult encode(Object input, com.mojang.serialization.DynamicOps ops, Object prefix) {
            return this.codec().encode(input, ops, prefix);
        }

        @Override
        public String toString() {
            return "RecursiveCodec[" + this.delegate + "]";
        }
    }
}
