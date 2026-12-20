import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

// Independent receiver, lambda, library and exception paths over mutable state.
public final class StateFixture {
    static final class Cell {
        int value;
        Cell(int value) { this.value = value; }
        void add(int delta) { value += delta; }
    }
    static final class WideCell {
        long value;
    }
    interface Step { int run(int input); }
    private static Cell unsetReceiver;
    static int trace;
    public static int snapshot() { return trace; }

    public static int copyMap(int x) {
        var source = new LinkedHashMap<String, Cell>();
        var first = new Cell(x);
        source.put("z", first);
        source.put("a", new Cell(7));
        var linked = new LinkedHashMap<>(source);
        var hashed = new HashMap<>(linked);
        source.clear();
        first.add(2);
        hashed.remove("a");
        trace = 100 * source.size() + 10 * linked.size() + hashed.size();
        if (x == 0) new LinkedHashMap<>((java.util.Map<?, ?>) null);
        if (linked.keySet().iterator().next() != "z") return -3;
        return linked.get("z") == hashed.get("z") ? hashed.get("z").value : -4;
    }
    static int divide(int x) { trace += 5; return Integer.MIN_VALUE / x; }

    static final class Factory {
        private static Cell build() { trace += 7; return new Cell(trace + 1); }
        private static Cell build(int unused) { trace += 99; return null; }
        private static Cell fail() { trace += 9; throw new IllegalStateException(); }
    }

    public static int reflectedArgument(int x) throws Exception {
        trace = 1;
        try {
            var method = Factory.class.getDeclaredMethod("build", x == 0 ? long.class : int.class);
            method.setAccessible(true);
            if (x == -1) method.invoke(null, "wrong");
            method.invoke(null, x);
            return trace;
        } catch (NoSuchMethodException expected) {
            return 31;
        } catch (IllegalArgumentException expected) {
            return 41;
        }
    }

    public static int reflected(int x) throws Exception {
        trace = 1;
        try {
            var method = Factory.class.getDeclaredMethod(x == 0 ? "missing" : x == 7 ? "fail" : "build");
            method.setAccessible(true);
            Cell result = (Cell)(x == -1 ? method.invoke(null, "wrong") : method.invoke(null));
            return result.value;
        } catch (java.lang.reflect.InvocationTargetException expected) {
            return expected.getCause() instanceof IllegalStateException ? 21 : -2;
        } catch (NoSuchMethodException expected) {
            return 31;
        } catch (IllegalArgumentException expected) {
            return 41;
        }
    }

    public static int slice(int x) {
        var b = new StringBuilder(2);
        b.append("config", 0, 6).append('/');
        trace = b.length();
        try {
            if (x == 7) b.append("server", 0, 6);
            else if (x == 0) b.append((CharSequence)null, 1, 4);
            else if (x == 31) b.append(b, 1, 5);
            else if (x == -1) b.append((char)0xd83d).append((char)0xde80);
            else b.append("bad", x, 2);
        } finally {
            trace = 100 * trace + b.length();
        }
        if (x == -1) return b.toString().length();
        if (!String.valueOf(b.charAt(6)).equals("/")) return -1;
        return b.toString().equals("config/server") ? 1 : b.charAt(7);
    }

    public static int callback(int x) {
        Cell cell = new Cell(x);
        Step cb = v -> { cell.add(v); return divide(v); };
        trace = 17;
        try {
            return cb.run(x);
        } catch (IllegalArgumentException wrong) {
            return -11;
        } catch (ArithmeticException expected) {
            trace += 29;
            return cell.value;
        } finally {
            trace += cell.value + 1;
        }
    }

    public static int collection(int x) {
        List<Cell> cells = new ArrayList<>();
        Cell shared = new Cell(7);
        cells.add(shared);
        cells.add(shared);
        cells.add(new Cell(3));
        trace = 1;
        cells.forEach(c -> { c.add(x); trace = 31 * trace + c.value; });
        return cells.get(0).value + cells.get(2).value;
    }

    public static int interrupted(int x) {
        List<Cell> cells = new ArrayList<>();
        cells.add(new Cell(2));
        cells.add(new Cell(3));
        cells.add(new Cell(5));
        trace = 11;
        RuntimeException marker = new IllegalStateException();
        try {
            cells.forEach(c -> {
                trace = 31 * trace + c.value;
                if (c.value == 3) throw marker;
                c.add(x);
            });
            return -17;
        } catch (RuntimeException caught) {
            return caught == marker ? cells.get(0).value + cells.get(2).value : -19;
        }
    }

    public static int escape(int x) {
        trace = x + 2;
        return divide(x);
    }

    public static int afterThrow(int x) {
        trace = 13;
        int result = divide(x);
        trace = 37;
        return result;
    }

    public static int arrayLength(int x) {
        Object[] values = x == 0 ? null : new Object[x < 0 ? 0 : 2];
        trace = 13;
        int length = values.length;
        trace = 37;
        return length;
    }

    public static int caughtArrayLength(int x) {
        try {
            return arrayLength(x);
        } catch (NullPointerException expected) {
            return trace;
        }
    }

    private static int invokeArgument(int x) {
        trace = 10 * trace + 7;
        return x;
    }

    public static int virtualReceiver(int x) {
        Cell receiver = x == 0 ? null : new Cell(3);
        trace = 1;
        receiver.add(invokeArgument(x));
        trace = 10 * trace + 9;
        return receiver.value;
    }

    public static int interfaceReceiver(int x) {
        Step receiver = x == 0 ? null : value -> {
            trace = 10 * trace + 3;
            return value + 4;
        };
        trace = 2;
        int result = receiver.run(invokeArgument(x));
        trace = 10 * trace + 9;
        return result;
    }

    public static int unsetReceiver(int x) {
        trace = 3;
        unsetReceiver.add(invokeArgument(x));
        trace = 39;
        return trace;
    }

    public static int caughtReceivers(int x) {
        int result;
        try {
            result = virtualReceiver(x);
        } catch (NullPointerException expected) {
            result = trace;
        }
        try {
            return 100 * result + interfaceReceiver(x);
        } catch (NullPointerException expected) {
            return 100 * result + trace;
        }
    }

    public static int duplicatedWideStore(int x) {
        var cell = new WideCell();
        long stored = cell.value = ((long) x << 32) | 23L;
        long previous = cell.value++;
        trace = (int) (cell.value >>> 32) ^ (int) cell.value;
        return 31 * (int) stored + (int) (previous >>> 32);
    }

    public static int remainder(int x) {
        trace = x - 2;
        return Integer.MIN_VALUE % x;
    }

    public static int wide(int x) {
        trace = x;
        try {
            long v = Long.MIN_VALUE / (long)x;
            trace += (int)(v >>> 32);
            return (int)(v ^ (Long.MIN_VALUE % (long)x));
        } catch (RuntimeException expected) {
            trace++;
            return 41;
        }
    }

    public static int iterator(int x) {
        List<Cell> list = new ArrayList<>();
        list.add(new Cell(x));
        var it = list.iterator();
        trace = it.next().value;
        try { return it.next().value; }
        catch (java.util.NoSuchElementException expected) {
            return it.hasNext() ? -5 : trace + 3;
        }
    }

    public static int bounds(int x) {
        List<Cell> list = new ArrayList<>();
        list.add(new Cell(11));
        trace = x;
        try {
            int old = list.set(x, new Cell(27)).value;
            return old + list.get(x).value;
        } catch (IndexOutOfBoundsException expected) {
            trace = list.get(0).value;
            return list.get(x).value;
        }
    }

    public static int optional(int x) {
        RuntimeException marker = new IllegalStateException();
        java.util.Optional<Cell> value = java.util.Optional.ofNullable(x == 0 ? null : new Cell(x));
        trace = 23;
        try {
            return value.orElseThrow(() -> { trace++; return marker; }).value;
        } catch (IllegalStateException expected) { return expected == marker ? 17 : -17; }
    }

    public static int required(int x) {
        trace = 1;
        try { return java.util.Objects.requireNonNull(x == 0 ? null : new Cell(x)).value; }
        catch (NullPointerException expected) { trace = 43; return -47; }
    }

    public static int floor(int x) {
        trace = x;
        int quotient = Math.floorDiv(Integer.MIN_VALUE, x);
        trace = Math.floorMod(31, x);
        return quotient;
    }

    static final class Stop extends RuntimeException {
        int code;
        Stop(int code) { this.code = code; }
    }

    static void rethrow(Stop signal) {
        try { throw signal; }
        catch (RuntimeException original) { trace++; throw original; }
        finally { trace += 7; }
    }

    public static int nested(int x) {
        Stop signal = new Stop(x);
        trace = 13;
        try {
            rethrow(signal);
            return -11;
        } catch (IllegalArgumentException wrong) {
            return -13;
        } catch (Exception caught) {
            return caught == signal && caught instanceof RuntimeException ? ((Stop)caught).code : -17;
        }
    }

    static final class Provider {
        static int apply(int x) { return 3 * x + 1; }
    }

    public static int missing(int x) {
        trace = x;
        try { return Provider.apply(x); }
        catch (Throwable bad) { return -1; }
    }
}
