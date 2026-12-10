package mmt.standin.com.mojang.serialization;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DataFixerUpper 6.0.8's DataResult.PartialResult (1.20.4's) on 7.0.14 (1.20.5's), which drops the class.
 *
 * Read from both libraries' files: 6.0.8's PartialResult was a failure's message (a Supplier) and the partial result, if
 * any; DataResult.get() gave it as the right side of an Either. 7.0.14 has DataResult.Error in its place, with
 * messageSupplier() and partialValue(). The old class as it was, made from an Error (DataResult.get).
 *
 * The game's primer does not cover DataFixerUpper; this is from the two libraries' code alone.
 */
public class DataResult$PartialResult {

    private final Supplier message;
    private final Optional partialResult;

    public DataResult$PartialResult(Supplier message, Optional partialResult) {
        this.message = message;
        this.partialResult = partialResult;
    }

    public DataResult$PartialResult map(Function function) {
        return new DataResult$PartialResult(message, partialResult.map(function));
    }

    public DataResult$PartialResult flatMap(Function function) {
        if (partialResult.isPresent()) {
            DataResult$PartialResult result = (DataResult$PartialResult) function.apply(partialResult.get());
            return new DataResult$PartialResult(() -> appendMessages(message(), result.message()), result.partialResult);
        }
        return new DataResult$PartialResult(message, Optional.empty());
    }

    public String message() {
        return (String) message.get();
    }

    private static String appendMessages(String first, String second) {
        return first + "; " + second;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        DataResult$PartialResult that = (DataResult$PartialResult) o;
        return Objects.equals(message, that.message) && Objects.equals(partialResult, that.partialResult);
    }

    @Override
    public int hashCode() {
        return 31 * message.hashCode() + partialResult.hashCode();
    }

    @Override
    public String toString() {
        return "DynamicException[" + message() + " " + partialResult + "]";
    }
}
