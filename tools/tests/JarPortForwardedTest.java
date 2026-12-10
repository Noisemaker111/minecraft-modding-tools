import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * A call to a method the new release dropped goes to the one method the old one's body forwarded to only where that body
 * passed its own arguments on unchanged and in order and returned what it got (MovedCalls.forwardedTo). Release 1.0's
 * Calc has aliases 2.0 dropped: sum and shift pass theirs on (a long among them, taking two slots, on a static and an
 * instance method), while span swaps its two, neg negates its argument and opposite negates the result. Each of those
 * calls one method and names nothing else, as the pure aliases do; called with the mod's arguments the kept method gives
 * another answer, so they are not retargeted (the old body is carried instead), and each call answers as 1.0 did.
 */
final class JarPortForwardedTest {

    static final String KEPT = """
            public static int add(int a, long b, int c) {
                return (int) (a * 100 + b * 10 + c);
            }
            public static int between(int from, int to) {
                return from * 10 + to;
            }
            public static int at(int i) {
                return i * 3;
            }
            public long move(long a, int b) {
                return a * 1000 + b;
            }
        """;

    static final String OLDER = """
        package net.minecraft.v7;
        public class Calc {
        """ + KEPT + """
            public static int sum(int a, long b, int c) {
                return add(a, b, c);
            }
            public long shift(long a, int b) {
                return move(a, b);
            }
            public static int span(int from, int to) {
                return between(to, from);
            }
            public static int neg(int i) {
                return at(-i);
            }
            public static int opposite(int i) {
                return -at(i);
            }
        }
        """;

    static final String NEWER = """
        package net.minecraft.v7;
        public class Calc {
        """ + KEPT + """
        }
        """;

    static final String MOD = """
        package n7;
        import net.minecraft.v7.Calc;
        public class Mine {
            public static String passed() {
                return Calc.sum(1, 2L, 3) + "," + new Calc().shift(4L, 5);
            }
            public static int swapped() {
                return Calc.span(1, 5);
            }
            public static int negated() {
                return Calc.neg(2);
            }
            public static int opposed() {
                return Calc.opposite(2);
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/forwarded-test").resolve("forwarded"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of("net/minecraft/v7/Calc.java", OLDER), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of("net/minecraft/v7/Calc.java", NEWER), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n7/Mine.java", MOD), scratch.resolve("older/classes"));

        GameDiff.Snap a = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");

        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"n7\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8));

        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "forwarded.jar", runs));
        Map<String, Object> changed = Json.object(runs.get(0).get("changed"));
        JarPortTest.expect(String.valueOf(changed.get("call to where the game or loader moved the method")).equals("2"),
            "only sum and shift are retargeted to the method they forwarded to: " + changed + ", unlinked " + runs.get(0).get("unlinked"));

        ClassLoader classes = JarPortBackStandinTest.load(newer, ported);
        String passed = run(classes, "passed");
        JarPortTest.expect(passed.equals("123,4005"), "sum and shift reach add and move with their arguments as they were: " + passed);
        // As 1.0 answered: between(5, 1), at(-2), -at(2). Retargeted, they were between(1, 5) = 15, at(2) = 6 and at(2) = 6.
        JarPortTest.expect(run(classes, "swapped").equals("51"), "span still swaps its arguments: " + run(classes, "swapped"));
        JarPortTest.expect(run(classes, "negated").equals("-6"), "neg still negates its argument: " + run(classes, "negated"));
        JarPortTest.expect(run(classes, "opposed").equals("-6"), "opposite still negates its result: " + run(classes, "opposed"));
        JarPortTest.finish("JarPortForwardedTest");
    }

    static String run(ClassLoader classes, String method) {
        try {
            return String.valueOf(classes.loadClass("n7.Mine").getMethod(method).invoke(null));
        } catch (ReflectiveOperationException | LinkageError failed) {
            return "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
    }
}
