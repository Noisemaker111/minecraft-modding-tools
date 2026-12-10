import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * A call the newer release folded into one, written back as the older release's two: 2.0's tess.begin(mode) returns
 * the builder it began, where 1.0 had tess.getBuilder() and then builder.begin(mode) on it, returning nothing. A rule
 * for the update back ("2.0 -> 1.0") writes it as $0.getBuilder()..begin($1): the builder, after begin($1) is called on
 * it. The learner reads the same from the game's own code (2.0's Screen calls begin, 1.0's the builder and begin on it).
 * Ported from 2.0 back to 1.0 with either the mod runs on 1.0's real classes; the rule for the update forward does not
 * apply to a port back (nor the one back to a port forward), so there the call stays a break. JarPortTest's own checks
 * are reused.
 */
final class JarPortCascadeTest {

    static final String BUF = """
        package net.minecraft.c8;
        public class Buf {
            int mode = -1;
            public void begin(int m) {
                mode = m;
            }
            public int mode() {
                return mode;
            }
        }
        """;

    /** 2.0: begin(mode) begins and returns a builder of its own, held in a field 1.0 does not have (so it is not copied back). */
    static final String NEWER = """
        package net.minecraft.c8;
        public class Tess {
            private final Buf made = new Buf();
            public Buf begin(int mode) {
                made.begin(mode);
                return made;
            }
            public int size() {
                return 3;
            }
        }
        """;

    static final String OLDER = """
        package net.minecraft.c8;
        public class Tess {
            private final Buf builder = new Buf();
            public Buf getBuilder() {
                return builder;
            }
        }
        """;

    /** The game's own use of the call in each release: 2.0's one call is 1.0's builder, then begin on it. */
    static final String NEWER_SCREEN = """
        package net.minecraft.c8;
        public class Screen {
            public static int render(Tess tess, int mode) {
                Buf b = tess.begin(mode);
                return b.mode();
            }
        }
        """;

    static final String OLDER_SCREEN = """
        package net.minecraft.c8;
        public class Screen {
            public static int render(Tess tess, int mode) {
                Buf b = tess.getBuilder();
                b.begin(mode);
                return b.mode();
            }
        }
        """;

    static final String MOD = """
        package n8;
        import net.minecraft.c8.*;
        public class Draw {
            public static int go(Tess tess) {
                Buf b = tess.begin(7);
                return b.mode();
            }
            public static int size(Tess tess) {
                return tess.size();
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]).resolve("cascade"));
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of("net/minecraft/c8/Tess.java", NEWER, "net/minecraft/c8/Buf.java", BUF,
            "net/minecraft/c8/Screen.java", NEWER_SCREEN), null);
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of("net/minecraft/c8/Tess.java", OLDER, "net/minecraft/c8/Buf.java", BUF,
            "net/minecraft/c8/Screen.java", OLDER_SCREEN), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n8/Draw.java", MOD), scratch.resolve("newer/classes"));

        JarPortTest.expect(FixExpr.parse("$0.getBuilder()..begin($1)") instanceof FixExpr.Then t && t.name().equals("begin")
                && t.target() instanceof FixExpr.Invoke i && i.name().equals("getBuilder") && t.args().equals(List.of(new FixExpr.Arg(1))),
            "x..m(args) parses as m(args) called on x, x kept: " + FixExpr.parse("$0.getBuilder()..begin($1)"));
        JarPortTest.expect(FixExpr.cascades("(a.B) $0.getBuilder()..begin($1)") && !FixExpr.cascades("a.B.say(\"x..y\")") && !FixExpr.cascades("$0.getBuilder()"),
            "an expression making a call for what it does, which a source port cannot write, is told from one that does not");
        JarPortTest.expect(JarPort.covers("2.0 -> 1.0", "2.0", "1.0") && JarPort.covers("1.21 -> 1.20.6 (mojmap)", "1.21.1", "1.20.4")
                && !JarPort.covers("1.0 -> 2.0", "2.0", "1.0") && !JarPort.covers("2.0 -> 1.0", "1.0", "2.0")
                && JarPort.covers("1.0 -> 2.0", "1.0", "2.0") && !JarPort.covers("2.0 -> 3.0", "1.0", "2.0") && !JarPort.covers("1.20.6 -> 1.20.4", "1.21.1", "1.20.6"),
            "an update back is crossed by a port back over it, and only by one; an update forward only by a port forward over it");

        String back = "{\"id\": \"begin-back\", \"jump\": \"2.0 -> 1.0\", \"inClass\": {\"net.minecraft.c8.Tess.begin\": \"$0.getBuilder()..begin($1)\", "
            + "\"net.minecraft.c8.Tess.size\": \"$0.nothing()\"}}";
        String forward = "{\"id\": \"begin-forward\", \"jump\": \"1.0 -> 2.0\", \"inClass\": {\"net.minecraft.c8.Tess.begin\": \"$0.getBuilder()..begin($1)\"}}";
        Path backBook = scratch.resolve("fixes-back.json"), forwardBook = scratch.resolve("fixes-forward.json");
        Files.writeString(backBook, "{\"rules\": [" + back + "]}");
        Files.writeString(forwardBook, "{\"rules\": [" + forward + "]}");

        // The rule for the update forward is not the port back's: the call stays a break.
        List<String> stale = port(scratch, newer, older, mod, forwardBook).unlinked;
        JarPortTest.expect(stale.equals(List.of("call: net.minecraft.c8.Tess.begin(I)Lnet/minecraft/c8/Buf;")),
            "a rule for the update forward leaves a port back alone: " + stale);

        // The same reading learned from the game's own code: 2.0's Screen calls begin, 1.0's the builder and begin on it.
        GameHop hop = new GameHop(GameDiff.read("2.0", List.copyOf(newer.values()), null, List.of()), GameDiff.read("1.0", List.copyOf(older.values()), null, List.of()));
        hop.run();
        List<String> lines = new ArrayList<>();
        String learned = null;
        for (GameLearner.Learned l : new GameLearner(hop).learn()) {
            lines.add(l.json("2.0 -> 1.0"));
            if ((l.owner() + "." + l.name() + l.desc()).equals("net.minecraft.c8.Tess.begin(I)Lnet/minecraft/c8/Buf;")) {
                learned = l.expr();
            }
        }
        JarPortTest.expect("$0.getBuilder()..begin($1)".equals(learned),
            "the learner reads the older release's builder with begin called on it, keeping the mode it would otherwise leave out: " + learned);
        Path learnedMap = scratch.resolve("route-learned.json");
        // And a retyped call for size() that does not link on 1.0 either: size() is still copied back.
        String retyped = "{\"step\": \"2.0 -> 1.0\", \"owner\": \"net.minecraft.c8.Tess\", \"from\": \"size\", \"desc\": \"()I\", \"at\": 0, \"as\": \"I\", "
            + "\"expr\": \"$0.nothing()\", \"votes\": 1, \"of\": 1}";
        Files.writeString(learnedMap, "{\"learned\": [" + String.join(",\n", lines) + "], \"retyped\": [" + retyped + "]}");
        Ported fromGame = port(scratch, newer, older, mod, null, learnedMap);
        JarPortTest.expect(fromGame.unlinked.isEmpty() && run(older, fromGame).equals("7;7;3"),
            "and the learned update back ports the mod, which runs on 1.0: " + fromGame.unlinked);

        Ported done = port(scratch, newer, older, mod, backBook);
        // Tess.size(), which 2.0 added, is copied back from 2.0's code although a rule names it: one that does not link
        // on 1.0 answers nothing.
        JarPortTest.expect(done.unlinked.isEmpty(), "the rule for the update back links the call, and one that does not link leaves the copy: " + done.unlinked);
        String trace = run(older, done);
        JarPortTest.expect(trace.equals("7;7;3"),
            "the ported call begins the older release's builder with the mod's mode and hands that builder on: " + trace);
        JarPortTest.finish("JarPortCascadeTest");
    }

    /** n8.Draw.go on a fresh 1.0 Tess, then that Tess's builder's mode: then Draw.size: "7;7;3" when the call began it with 7 and size() ran 2.0's code. */
    static String run(Map<String, byte[]> older, Ported ported) {
        Map<String, byte[]> classes = new HashMap<>(older);
        for (var e : ported.entries.entrySet()) {
            if (e.getKey().endsWith(".class")) {
                classes.put(e.getKey().substring(0, e.getKey().length() - 6), e.getValue());
            }
        }
        ClassLoader loader = new ClassLoader(null) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name.replace('.', '/'));
                if (bytes == null) {
                    return Class.forName(name, false, ClassLoader.getPlatformClassLoader());
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        };
        try {
            Class<?> tess = loader.loadClass("net.minecraft.c8.Tess");
            Object t = tess.getConstructor().newInstance();
            Object got = loader.loadClass("n8.Draw").getMethod("go", tess).invoke(null, t);
            Object builder = tess.getMethod("getBuilder").invoke(t);
            Object size = loader.loadClass("n8.Draw").getMethod("size", tess).invoke(null, t);
            return got + ";" + loader.loadClass("net.minecraft.c8.Buf").getMethod("mode").invoke(builder) + ";" + size;
        } catch (ReflectiveOperationException | LinkageError failed) {
            return "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
    }

    record Ported(Map<String, byte[]> entries, List<String> unlinked) {}

    static Ported port(Path scratch, Map<String, byte[]> newer, Map<String, byte[]> older, Map<String, byte[]> mod, Path book) throws Exception {
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");
        return port(scratch, newer, older, mod, book, map);
    }

    static Ported port(Path scratch, Map<String, byte[]> newer, Map<String, byte[]> older, Map<String, byte[]> mod, Path book, Path map) throws Exception {
        GameDiff.Snap a = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        GameDiff.Snap b = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        b.loaderVersion = "1.0.1";
        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(newer::get, null, newer);
        port.newCode = new GameCode(older::get, null, older);
        if (book != null) {
            port.fixes(book);
        }
        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"n8\"\n".getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> entries = JarPortTest.entries(port.port(JarPortTest.jar(files), "cascade.jar", runs));
        return new Ported(entries, Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList());
    }
}
