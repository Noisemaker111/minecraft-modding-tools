package mmt.standin.com.mojang.serialization;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * DataFixerUpper 7.0.14's DataResult (1.20.5's) on 6.0.8 (1.20.4's), for a port back.
 *
 * Read from both libraries' files: 7.0 made DataResult an interface of two records, Success and Error, where 6.0 was one
 * class holding an Either of the result or a PartialResult (the message and an optional partial value). 7.0's error()
 * gives the Error, which is itself a DataResult; the stand-in DataResult$Error became this DataResult, so error() gives
 * this result when it failed (6.0's error() gives the PartialResult, whose message is the same). The rest is 7.0's own
 * code on 6.0's members: isSuccess() is a Success, which is 6.0's result() being present; getOrThrow() and
 * getPartialOrThrow() throw IllegalStateException with the message, as 7.0's defaults do; mapOrElse, ifSuccess and
 * ifError hand the value or the failed result on.
 * The game's primer does not cover DataFixerUpper; this is from the two libraries' code alone.
 */
public final class DataResult {

    private DataResult() {}

    public static Optional error(com.mojang.serialization.DataResult self) {
        return self.error().isPresent() ? Optional.of(self) : Optional.empty();
    }

    public static boolean isSuccess(com.mojang.serialization.DataResult self) {
        return self.result().isPresent();
    }

    public static boolean isError(com.mojang.serialization.DataResult self) {
        return !self.result().isPresent();
    }

    public static Optional resultOrPartial(com.mojang.serialization.DataResult self) {
        return self.resultOrPartial((Consumer) message -> {});
    }

    public static Object getOrThrow(com.mojang.serialization.DataResult self) {
        return getOrThrow(self, (Function<String, IllegalStateException>) IllegalStateException::new);
    }

    public static Object getOrThrow(com.mojang.serialization.DataResult self, Function exception) {
        Optional result = self.result();
        if (result.isPresent()) {
            return result.get();
        }
        throw Raise.<RuntimeException>raise((Throwable) exception.apply(DataResult$Error.message(self)));
    }

    public static Object getPartialOrThrow(com.mojang.serialization.DataResult self) {
        return getPartialOrThrow(self, (Function<String, IllegalStateException>) IllegalStateException::new);
    }

    public static Object getPartialOrThrow(com.mojang.serialization.DataResult self, Function exception) {
        Optional result = resultOrPartial(self);
        if (result.isPresent()) {
            return result.get();
        }
        throw Raise.<RuntimeException>raise((Throwable) exception.apply(DataResult$Error.message(self)));
    }

    public static Object mapOrElse(com.mojang.serialization.DataResult self, Function success, Function error) {
        Optional result = self.result();
        return result.isPresent() ? success.apply(result.get()) : error.apply(self);
    }

    public static com.mojang.serialization.DataResult ifSuccess(com.mojang.serialization.DataResult self, Consumer success) {
        self.result().ifPresent(success);
        return self;
    }

    public static com.mojang.serialization.DataResult ifError(com.mojang.serialization.DataResult self, Consumer error) {
        if (!self.result().isPresent()) {
            error.accept(self);
        }
        return self;
    }

    public static String appendMessages(String first, String second) {
        return first + "; " + second;
    }

    /** 7.0's getOrThrow(Function) throws what the function makes, checked or not: a nested class, so it answers no old member. */
    public static final class Raise {

        private Raise() {}

        @SuppressWarnings("unchecked")
        public static <E extends Throwable> RuntimeException raise(Throwable t) throws E {
            throw (E) t;
        }
    }
}
