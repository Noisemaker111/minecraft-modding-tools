import java.util.ArrayList;
import java.util.List;

// Keep the count across calls so retrying any frame after a throw is observable.
public final class IndexOfFixture {
    static int comparisons;
    public static int snapshot() { return comparisons; }

    static final class Query {
        final int key;
        List<Query> replaceNext;
        Query(int key) { this.key = key; }

        @Override public boolean equals(Object other) {
            comparisons++;
            if (key == 7) throw new IllegalStateException();
            if (replaceNext != null && other != this) replaceNext.set(1, this);
            return other instanceof Query q && key == q.key;
        }
    }

    public static int byEquality(int key) {
        List<Query> values = new ArrayList<>();
        values.add(new Query(-13));
        values.add(null);
        values.add(new Query(31));
        values.add(new Query(31));
        Query query = new Query(key);
        // A snapshot would miss the replacement. An identity shortcut would
        // skip the second comparison, leaving the wrong count.
        if (key == 0) query.replaceNext = values;
        try {
            return values.indexOf(query);
        } catch (IllegalStateException failure) {
            // The handler requires interpreter fallback in the native-first loader.
            throw failure;
        }
    }

    public static int byList(int key) {
        var left = new ArrayList<Query>();
        var right = new ArrayList<Query>();
        int before = comparisons;
        if (!left.equals(right) || left.equals(null) || left.equals(new Object())) return -1;
        var probe = new Query(key);
        left.add(probe);
        if (left.equals(right) || comparisons != before) return -2;
        left.add(null);
        right.add(new Query(key));
        right.add(probe);
        if (key == 0) probe.replaceNext = left;
        boolean result = java.util.Objects.equals(left, right);
        return (result ? 100 : 0) + comparisons - before;
    }

    public static int byObjects(int key) {
        var query = new Query(key);
        int before = comparisons;
        if (!java.util.Objects.equals(query, query)
                || java.util.Objects.equals(null, query) || before != comparisons) return -1;
        boolean same = java.util.Objects.equals(query, new Query(31));
        return (same ? 100 : 0) + comparisons - before;
    }

    public static int byIdentity(int key) {
        ArrayList<Object> values = new ArrayList<>();
        Runnable token = () -> { throw new IllegalArgumentException(); };
        values.add(new Object());
        values.add(null);
        values.add(token);
        return values.indexOf(key < 0 ? token : key == 0 ? null : new Object());
    }
}
