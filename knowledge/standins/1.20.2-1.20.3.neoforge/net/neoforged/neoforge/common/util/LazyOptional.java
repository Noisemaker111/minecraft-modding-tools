package mmt.standin.net.neoforged.neoforge.common.util;

import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.neoforged.neoforge.common.util.NonNullConsumer;
import net.neoforged.neoforge.common.util.NonNullFunction;
import net.neoforged.neoforge.common.util.NonNullPredicate;
import net.neoforged.neoforge.common.util.NonNullSupplier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * NeoForge 20.2.93's LazyOptional resolves its supplier once, checks presence without resolving, and notifies listeners
 * when invalidated. NeoForge 20.3.8 removed the type as capabilities moved to direct lookup. Keep its value and
 * invalidation semantics for old callers and bridge only those loader APIs with equivalent lookups.
 */
public final class LazyOptional {

    private static final LazyOptional EMPTY = new LazyOptional(null);
    private static final Logger LOGGER = LogManager.getLogger();

    private final NonNullSupplier supplier;
    private final Set<NonNullConsumer> listeners = new HashSet<>();
    private boolean valid = true;
    private boolean resolved;
    private Object value;

    private LazyOptional(NonNullSupplier supplier) {
        this.supplier = supplier;
    }

    public static LazyOptional of(NonNullSupplier supplier) {
        return supplier == null ? EMPTY : new LazyOptional(supplier);
    }

    public static LazyOptional empty() {
        return EMPTY;
    }

    public LazyOptional cast() {
        return this;
    }

    public synchronized boolean isPresent() {
        return valid && supplier != null;
    }

    private synchronized Object getValue() {
        if (!isPresent()) {
            return null;
        }
        if (!resolved) {
            value = supplier.get();
            if (value == null) {
                LOGGER.warn("Supplier should not return null value");
            }
            resolved = true;
        }
        return valid ? value : null;
    }

    private Object requireValue() {
        Object result = getValue();
        if (result == null) {
            throw new IllegalStateException("LazyOptional is empty or otherwise returned null from getValue() unexpectedly");
        }
        return result;
    }

    public void ifPresent(NonNullConsumer consumer) {
        Objects.requireNonNull(consumer);
        Object result = getValue();
        if (result != null && isPresent()) {
            consumer.accept(result);
        }
    }

    public LazyOptional lazyMap(NonNullFunction mapper) {
        Objects.requireNonNull(mapper);
        return isPresent() ? of(() -> mapper.apply(requireValue())) : EMPTY;
    }

    public synchronized Optional map(NonNullFunction mapper) {
        Objects.requireNonNull(mapper);
        return isPresent() ? Optional.of(mapper.apply(requireValue())) : Optional.empty();
    }

    public Optional filter(NonNullPredicate predicate) {
        Objects.requireNonNull(predicate);
        Object result = getValue();
        return result != null && predicate.test(result) ? Optional.of(result) : Optional.empty();
    }

    public synchronized Optional resolve() {
        return isPresent() ? Optional.of(requireValue()) : Optional.empty();
    }

    public Object orElse(Object fallback) {
        Object result = getValue();
        return result == null ? fallback : result;
    }

    public Object orElseGet(NonNullSupplier fallback) {
        Object result = getValue();
        return result == null ? fallback.get() : result;
    }

    public Object orElseThrow(NonNullSupplier exception) throws Throwable {
        Object result = getValue();
        if (result == null) {
            throw (Throwable) exception.get();
        }
        return result;
    }

    public void addListener(NonNullConsumer listener) {
        Objects.requireNonNull(listener);
        synchronized (this) {
            if (isPresent()) {
                listeners.add(listener);
                return;
            }
        }
        listener.accept(this);
    }

    public void invalidate() {
        Set<NonNullConsumer> pending;
        synchronized (this) {
            if (!isPresent()) {
                return;
            }
            valid = false;
            pending = Set.copyOf(listeners);
            listeners.clear();
        }
        for (NonNullConsumer listener : pending) {
            listener.accept(this);
        }
    }
}
