package mmt.standin.com.mojang.serialization;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * DataFixerUpper 7.0.14's DataResult.Error (1.20.5's) on 6.0.8 (1.20.4's), which has no such class, for a port back.
 *
 * Read from both libraries' files: 7.0's Error is the record a failed DataResult is (messageSupplier, partialValue,
 * lifecycle). 6.0 has one DataResult class whose failure holds a PartialResult with the same message and partial value,
 * so an Error is a failed 6.0 DataResult: a value is one when its error() is present, its message is the PartialResult's,
 * its partial value is what resultOrPartial gives, and new Error(...) is DataResult.error(...) with or without the partial
 * value. A failed 6.0 result stays the DataResult class at run time, so code that asks for Error's record class by name
 * (reflection) sees DataResult.
 * The game's primer does not cover DataFixerUpper; this is from the two libraries' code alone.
 */
public final class DataResult$Error {

    private DataResult$Error() {}

    public static boolean isInstance(Object value) {
        return value instanceof com.mojang.serialization.DataResult result && result.error().isPresent();
    }

    public static com.mojang.serialization.DataResult init(Supplier message, Optional partial, com.mojang.serialization.Lifecycle lifecycle) {
        return partial.isPresent() ? com.mojang.serialization.DataResult.error(message, partial.get(), lifecycle) : com.mojang.serialization.DataResult.error(message, lifecycle);
    }

    public static String message(com.mojang.serialization.DataResult self) {
        return ((com.mojang.serialization.DataResult.PartialResult) self.error().get()).message();
    }

    public static Supplier messageSupplier(com.mojang.serialization.DataResult self) {
        String message = message(self);
        return () -> message;
    }

    public static Optional partialValue(com.mojang.serialization.DataResult self) {
        return self.resultOrPartial((Consumer) message -> {});
    }
}
