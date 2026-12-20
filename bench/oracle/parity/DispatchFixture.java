public final class DispatchFixture {
    interface Op { int apply(int x); }
    static class Base implements Op {
        int state;
        public int apply(int x) { return state += x; }
        public long apply(long x) { return state -= 100; }
    }
    static final class Child extends Base {
        public int apply(int x) { return super.apply(3 * x); }
    }
    static int saved;
    public static int virtual(int x) {
        Base b = new Child();
        b.apply(x);
        return b.state;
    }
    public static int bound(int x) {
        Base b = new Child();
        Op cb = b::apply;
        cb.apply(x);
        return b.state;
    }
    public static int captured(int x) {
        int offset = x + 1;
        Op cb = v -> saved += offset + v;
        return cb.apply(x);
    }
    public static int read(int x) { return saved + x; }

    private static long combine(long left, long right) {
        return (left << 5) ^ (right >>> 32);
    }

    public static int wideArguments(int x, int y) {
        return (int) combine(x, ((long) y << 32) | 7L);
    }

    // The sum is rounded to float before the subtraction.
    public static int roundedSum(int x) {
        float base = 16777216.0f;
        return (int) ((base + x) - base);
    }

    static int initializations;
    interface RootProvider { int VALUE = initialize(41); }
    interface ViaProvider extends RootProvider {}
    static class Proxy implements ViaProvider {
        static int unrelated = initialize(99);
    }
    private static int initialize(int value) {
        initializations++;
        return value;
    }
    public static int interfaceField(int x) {
        return Proxy.VALUE + x + 100 * initializations;
    }
}
