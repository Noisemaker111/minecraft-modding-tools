package java.lang;

/**
 * HotSpot's side of `mmt diff-trace`: instrumented classes call this, and each call is one line. A Blood runtime
 * answers the same calls inside its VM and writes the same lines. Patched into java.base so instrumented platform
 * classes can call it too.
 *
 * Properties: mmt.trace (output file), mmt.limit (events after which the process stops).
 */
public final class MmtTrace {
    private static java.io.OutputStream out;
    private static Thread main;
    private static boolean busy;
    private static long left;
    private static final byte[] BUFFER = new byte[1 << 16];
    private static int used;

    private MmtTrace() {}

    private static boolean on() {
        if (busy) return false;
        Thread now = Thread.currentThread();
        if (out == null) {
            busy = true;
            try {
                String path = System.getProperty("mmt.trace");
                if (path == null) return false;
                out = new java.io.FileOutputStream(path);
                left = Long.getLong("mmt.limit", Long.MAX_VALUE);
                main = now;
                Runtime.getRuntime().addShutdownHook(new Thread() {
                    @Override
                    public void run() {
                        drain();
                    }
                });
            } catch (java.io.IOException e) {
                return false;
            } finally {
                busy = false;
            }
        }
        return now == main && left > 0;
    }

    private static synchronized void drain() {
        try {
            out.write(BUFFER, 0, used);
            used = 0;
            out.flush();
        } catch (java.io.IOException e) {
            left = 0;
        }
    }

    private static void line(char kind, int site, String value) {
        busy = true;
        try {
            String s = "mmt " + kind + " I" + site + " " + value + "\n";
            byte[] bytes = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            if (used + bytes.length > BUFFER.length) drain();
            System.arraycopy(bytes, 0, BUFFER, used, bytes.length);
            used += bytes.length;
            if (--left == 0) {
                drain();
                Runtime.getRuntime().halt(0);
            }
        } finally {
            busy = false;
        }
    }

    public static void e(int method) {
        if (on()) line('e', method, "");
    }

    public static void x(int method) {
        if (on()) line('x', method, "");
    }

    public static void v(int site) {
        if (on()) line('v', site, "");
    }

    public static void i(int value, int site) {
        if (on()) line('r', site, "I" + value);
    }

    public static void j(long value, int site) {
        if (on()) line('r', site, "J" + value);
    }

    public static void f(float value, int site) {
        if (on()) line('r', site, "F" + Integer.toUnsignedString(Float.floatToRawIntBits(value)));
    }

    public static void d(double value, int site) {
        if (on()) line('r', site, "D" + Long.toUnsignedString(Double.doubleToRawLongBits(value)));
    }

    public static void a(Object value, int site) {
        if (!on()) return;
        busy = true;
        String text = describe(value);
        busy = false;
        line('r', site, text);
    }

    public static void c(Object thrown, int site) {
        if (!on()) return;
        busy = true;
        String text = describe(thrown);
        busy = false;
        line('c', site, text);
    }

    /** Content where it is the same on every VM (strings, boxes), otherwise only the class. */
    private static String describe(Object value) {
        if (value == null) return "n";
        if (value instanceof String s) {
            if (s.length() > 200) s = s.substring(0, 200);
            return "s" + s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
        }
        if (value instanceof Integer n) return "bI" + n.intValue();
        if (value instanceof Long n) return "bJ" + n.longValue();
        if (value instanceof Boolean n) return "bZ" + (n.booleanValue() ? 1 : 0);
        return "o" + value.getClass().getName().replace('.', '/');
    }
}
