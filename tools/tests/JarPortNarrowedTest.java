import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.lang.reflect.Method;
import java.util.*;

/**
 * A port back across an event the newer loader split by phase. Release 2.0 posts Tick.Pre and Tick.Post, as NeoForge 20.5
 * posts ClientTickEvent.Pre and Post; release 1.0 posts one Ticked with an end flag at both phases, as 20.4 posts
 * TickEvent.ClientTickEvent at START and END. The stand-in for Tick.Post extends Ticked and says by isInstance which
 * Ticked it was (knowledge/standins/2.0-1.0/), so the mod's listener and the lambda it hands the bus take a Ticked and
 * return at once for the other phase: ported back, each runs once a tick, at the end, as it did on 2.0. Overloads for
 * Tick.Pre and Tick.Post are one method on 1.0 (both take a Ticked); they are renamed apart, and calls and method
 * references follow.
 */
final class JarPortNarrowedTest {

    static final String NEWER_TICK = """
        package net.minecraft.v8;
        public abstract class Tick {
            public static class Pre extends Tick {
            }
            public static class Post extends Tick {
            }
        }
        """;

    static final String OLDER_TICKED = """
        package net.minecraft.v8;
        public class Ticked {
            public final boolean end;
            public Ticked(boolean end) {
                this.end = end;
            }
        }
        """;

    static final String MOD = """
        package n8;
        import java.util.function.Consumer;
        import net.minecraft.v8.Tick;
        public class Listen {
            public static String seen = "";
            public static void onTick(Tick.Post event) {
                seen += "post;";
            }
            public static Consumer<Tick.Post> lambda(String tag) {
                return event -> seen += tag;
            }
            public static void onBoth(Tick.Pre event) {
                seen += "pre;";
            }
            public static void onBoth(Tick.Post event) {
                seen += "post;";
            }
            public static void both(Tick.Pre pre, Tick.Post post) {
                onBoth(pre);
                onBoth(post);
            }
            public static Consumer<Tick.Post> reference() {
                return Listen::onBoth;
            }
        }
        """;

    static final String STANDIN_POST = """
        package mmt.standin.net.minecraft.v8;
        public final class Tick$Post extends net.minecraft.v8.Ticked {
            private Tick$Post() {
                super(true);
            }
            public static boolean isInstance(Object value) {
                return value instanceof net.minecraft.v8.Ticked && ((net.minecraft.v8.Ticked) value).end;
            }
        }
        """;

    static final String STANDIN_PRE = """
        package mmt.standin.net.minecraft.v8;
        public final class Tick$Pre extends net.minecraft.v8.Ticked {
            private Tick$Pre() {
                super(false);
            }
            public static boolean isInstance(Object value) {
                return value instanceof net.minecraft.v8.Ticked && !((net.minecraft.v8.Ticked) value).end;
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]).resolve("narrowed"));
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of("net/minecraft/v8/Tick.java", NEWER_TICK), null);
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of("net/minecraft/v8/Ticked.java", OLDER_TICKED), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n8/Listen.java", MOD), scratch.resolve("newer/classes"));

        GameDiff.Snap a = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        GameDiff.Snap b = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        b.loaderVersion = "1.0.1";
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");
        Path standins = scratch.resolve("standins/2.0-1.0/net/minecraft/v8");
        Files.createDirectories(standins);
        Files.writeString(standins.resolve("Tick$Post.java"), STANDIN_POST);
        Files.writeString(standins.resolve("Tick$Pre.java"), STANDIN_PRE);

        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"n8\"\n".getBytes(StandardCharsets.UTF_8));

        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(newer::get, null, newer);
        port.newCode = new GameCode(older::get, null, older);
        port.standIn.standins(List.of(scratch.resolve("standins/2.0-1.0")));
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "narrowed.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "the mod links against 1.0 with the stand-in: " + unlinked);

        String seen;
        String overloads = "";
        try {
            ClassLoader loader = JarPortBackStandinTest.load(older, ported);
            Class<?> listen = loader.loadClass("n8.Listen"), ticked = loader.loadClass("net.minecraft.v8.Ticked");
            Object start = ticked.getConstructor(boolean.class).newInstance(false), end = ticked.getConstructor(boolean.class).newInstance(true);
            // As 1.0's loader posts it: one Ticked at each phase, to the listener and to the lambda.
            listen.getMethod("onTick", ticked).invoke(null, start);
            listen.getMethod("onTick", ticked).invoke(null, end);
            Object lambda = listen.getMethod("lambda", String.class).invoke(null, "lambda;");
            java.util.function.Consumer<Object> consumer = (java.util.function.Consumer<Object>) lambda;
            consumer.accept(start);
            consumer.accept(end);
            seen = String.valueOf(listen.getField("seen").get(null));
            listen.getField("seen").set(null, "");
            // onBoth(Tick.Pre) and onBoth(Tick.Post) are both onBoth(Ticked) on 1.0: renamed apart, each still runs for its phase
            // only, from a call and from a method reference.
            Method both = listen.getMethod("both", ticked, ticked);
            both.invoke(null, start, end);
            both.invoke(null, end, start);
            java.util.function.Consumer<Object> reference = (java.util.function.Consumer<Object>) listen.getMethod("reference").invoke(null);
            reference.accept(start);
            reference.accept(end);
            overloads = String.valueOf(listen.getField("seen").get(null));
        } catch (ReflectiveOperationException | LinkageError | ClassCastException failed) {
            seen = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(seen.equals("post;lambda;"), "the listener and the lambda run for the end phase only, as for 2.0's Tick.Post: " + seen);
        JarPortTest.expect(overloads.equals("pre;post;post;"), "overloads one once each split class is the class it narrows are renamed apart and keep their phase: " + overloads);
        JarPortTest.finish("JarPortNarrowedTest");
    }
}
