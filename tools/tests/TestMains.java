import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Runs many test classes' mains in this one JVM, side by side, instead of one JVM each.
 *
 *   java -cp CLASSES:asm.jar TestMains SCRATCH CLASSES_DIR asm.jar[:more.jar] TestA TestB ...
 *
 * Each test gets a class loader of its own over the compiled classes, so its statics (JarPortTest.failures, the
 * porter's own) start fresh as they did in a JVM of its own, and SCRATCH/TestName as its one argument. Its output is
 * kept apart from the others' and printed whole when it ends. A test fails by throwing (or by exiting through
 * System.exit, which no test here does any more: it would end every test). The jar-port check started 52 JVMs, up to
 * one per core at once, and with self-test's beside it froze a 24-thread Windows PC (2026-12-08); here the JVM boots
 * once and its compiled porter code is shared by every test. Exits 1 when any test failed.
 */
public final class TestMains {

    /** Where System.out and System.err go on this thread and the threads it starts: the running test's own buffer. */
    static final InheritableThreadLocal<PrintStream> OWN = new InheritableThreadLocal<>();

    static final class Routed extends OutputStream {
        final PrintStream fallback;

        Routed(PrintStream fallback) {
            this.fallback = fallback;
        }

        PrintStream target() {
            PrintStream own = OWN.get();
            return own == null ? fallback : own;
        }

        @Override public void write(int b) {
            target().write(b);
        }

        @Override public void write(byte[] b, int off, int len) {
            target().write(b, off, len);
        }

        @Override public void flush() {
            target().flush();
        }
    }

    record Outcome(String name, boolean ok, double seconds, String output) {}

    /** Sort by compiled class-file size descending so the heaviest test starts at t=0 without hardcoding test names. */
    static long classBytes(List<Path> dirs, String name) {
        String rel = name.replace('.', '/') + ".class";
        for (Path dir : dirs) {
            Path file = dir.resolve(rel);
            try {
                if (Files.isRegularFile(file)) {
                    return Files.size(file);
                }
            } catch (IOException ignored) {
                // fall through
            }
        }
        return 0L;
    }

    public static void main(String[] args) throws Exception {
        Path scratch = Path.of(args[0]);
        List<URL> jarUrls = new ArrayList<>();
        List<URL> dirUrls = new ArrayList<>();
        List<Path> dirPaths = new ArrayList<>();
        for (String entry : args[1].split(File.pathSeparator)) {
            Path p = Path.of(entry);
            URL url = p.toUri().toURL();
            if (entry.endsWith(".jar")) {
                jarUrls.add(url);
            } else {
                dirUrls.add(url);
                dirPaths.add(p);
            }
        }
        // Stateless library JARs (ASM) load once into a shared parent; each test still isolates all porter/test classes.
        ClassLoader sharedLibs = jarUrls.isEmpty()
            ? ClassLoader.getPlatformClassLoader()
            : new URLClassLoader("shared-libs", jarUrls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader());
        URL[] testDirs = dirUrls.toArray(URL[]::new);
        List<String> tests = Arrays.asList(args).subList(2, args.length);
        List<Integer> order = new ArrayList<>(tests.size());
        for (int i = 0; i < tests.size(); i++) {
            order.add(i);
        }
        order.sort(Comparator.comparingLong((Integer i) -> classBytes(dirPaths, tests.get(i))).reversed());
        PrintStream out = System.out;
        PrintStream err = System.err;
        System.setOut(new PrintStream(new Routed(out), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new Routed(err), true, StandardCharsets.UTF_8));
        long started = System.nanoTime();
        var pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
        @SuppressWarnings("unchecked")
        Future<Outcome>[] runs = new Future[tests.size()];
        for (int i : order) {
            String test = tests.get(i);
            runs[i] = pool.submit(() -> run(test, testDirs, sharedLibs, scratch.resolve(test)));
        }
        int failed = 0;
        for (Future<Outcome> run : runs) {
            Outcome outcome = run.get();
            if (!outcome.ok()) {
                failed++;
            }
            String text = outcome.output().strip();
            String last = text.isEmpty() ? "" : text.substring(text.lastIndexOf('\n') + 1);
            if (outcome.ok()) {
                out.printf("ok   %s (%.1f s)  %s%n", outcome.name(), outcome.seconds(), last);
            } else {
                out.printf("FAIL %s (%.1f s)%n%s%n", outcome.name(), outcome.seconds(), tail(text, 4000));
            }
        }
        pool.shutdownNow();
        out.printf("%d of %d tests passed in one JVM in %.1f s%n", tests.size() - failed, tests.size(), (System.nanoTime() - started) / 1e9);
        out.flush();
        // A test may leave a server thread running (JarPortJavaTest's download stand-in): the verdict is in, so stop here.
        System.exit(failed == 0 ? 0 : 1);
    }

    static Outcome run(String test, URL[] testDirs, ClassLoader sharedLibs, Path scratch) {
        var buffer = new ByteArrayOutputStream();
        var own = new PrintStream(buffer, true, StandardCharsets.UTF_8);
        OWN.set(own);
        long started = System.nanoTime();
        boolean ok;
        Thread thread = Thread.currentThread();
        ClassLoader before = thread.getContextClassLoader();
        try (var loader = new URLClassLoader(test, testDirs, sharedLibs)) {
            thread.setContextClassLoader(loader);
            var main = loader.loadClass(test).getMethod("main", String[].class);
            main.setAccessible(true); // most test classes are package-private
            main.invoke(null, (Object) new String[] { scratch.toString() });
            ok = true;
        } catch (java.lang.reflect.InvocationTargetException thrown) {
            thrown.getCause().printStackTrace(own);
            ok = false;
        } catch (Throwable thrown) {
            thrown.printStackTrace(own);
            ok = false;
        } finally {
            thread.setContextClassLoader(before);
            OWN.remove();
        }
        own.flush();
        return new Outcome(test, ok, (System.nanoTime() - started) / 1e9, buffer.toString(StandardCharsets.UTF_8));
    }

    static String tail(String text, int chars) {
        return text.length() <= chars ? text : "..." + text.substring(text.length() - chars);
    }
}
