package mmt.standin.net.minecraft.util;

import com.google.common.collect.FluentIterable;
import java.util.ArrayList;
import java.util.List;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * 1.17.1's RewindableStream caches elements on first traversal and restarts each new stream at index zero.
 * The 1.18 game replaced the rewindable collision collection with Iterable. Keep the lazy replay
 * of a one-shot stream while exposing the collection in the form 1.18's Shapes.collide reads.
 */
public final class RewindableStream {

    private RewindableStream() {}

    public static <T> FluentIterable init(Stream<T> stream) {
        List<T> cache = new ArrayList<>();
        Spliterator<T> source = stream.spliterator();
        Iterable<T> replay = () -> Spliterators.iterator(new Cursor<>(cache, source));
        return FluentIterable.from(replay);
    }

    @SuppressWarnings("unchecked")
    public static <T> Stream<T> getStream(FluentIterable shapes) {
        return StreamSupport.stream(shapes.spliterator(), false);
    }

    private static final class Cursor<T> extends Spliterators.AbstractSpliterator<T> {
        private final List<T> cache;
        private final Spliterator<T> source;
        private int index;

        Cursor(List<T> cache, Spliterator<T> source) {
            super(Long.MAX_VALUE, 0);
            this.cache = cache;
            this.source = source;
        }

        @Override
        public boolean tryAdvance(Consumer<? super T> action) {
            if (index == cache.size() && !source.tryAdvance(cache::add)) {
                return false;
            }
            action.accept(cache.get(index++));
            return true;
        }
    }
}
