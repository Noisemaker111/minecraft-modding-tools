import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * A stand-in's hook run before the rest of a call's arguments are worked out (KeyFirst), as 1.21.1's
 * Registry.register(registry, id, new Block(Properties.of())) on 1.21.2. Release 2.0's Thing(Props) needs the registry id
 * in its properties ("id not set" without one), as 1.21.2's Item and Block constructors do; 1.0's took none. The mod makes
 * its thing in Reg.put's last argument, after the registry and the id: the hook Reg$Loader.put$before, a part of the Reg
 * stand-in written in the loader's folder, is handed those and the properties made for the value take the id.
 *
 * The id comes from a constant, a call that takes arguments of its own, a ternary, or a local loaded again, and a long and
 * a ternary come after it; the thing is also made in a ternary. A call no hook fits (Reg.other) is left as it was.
 */
final class JarPortKeyFirstTest {

    static final String OLDER_THING = """
        package net.minecraft.v9;
        public class Thing {
            public final String name;
            public Thing(Props props) {
                name = "old";
            }
        }
        """;

    static final String NEWER_THING = """
        package net.minecraft.v9;
        public class Thing {
            public final String name;
            public Thing(Props props) {
                if (props.id == null) {
                    throw new NullPointerException("Thing id not set");
                }
                name = props.id;
            }
        }
        """;

    static final String PROPS = """
        package net.minecraft.v9;
        public class Props {
            public String id;
            public Props setId(String id) {
                this.id = id;
                return this;
            }
        }
        """;

    static final String REG = """
        package net.minecraft.v9;
        public class Reg {
            public static Object put(Reg registry, String id, Object value) {
                return value;
            }
            public static Object later(Reg registry, String id, long weight, Object value) {
                return value;
            }
            public static Object other(Reg registry, String id, Object value) {
                return value;
            }
        }
        """;

    static final String MOD = """
        package n9;
        import net.minecraft.v9.Props;
        import net.minecraft.v9.Reg;
        import net.minecraft.v9.Thing;
        public class Mine {
            static final Reg REG = new Reg();
            static String id(String namespace, String path) {
                return namespace + ":" + path;
            }
            public static String constant() {
                return ((Thing) Reg.put(REG, "mine:rock", new Thing(new Props()))).name;
            }
            public static String called() {
                return ((Thing) Reg.put(REG, id("mine", "pebble"), new Thing(new Props()))).name;
            }
            public static String chosen(boolean big) {
                return ((Thing) Reg.put(REG, big ? "mine:boulder" : "mine:stone", new Thing(new Props()))).name;
            }
            public static String either(boolean big) {
                return ((Thing) Reg.put(REG, "mine:either", big ? new Thing(new Props()) : new Thing(new Props().setId("mine:own")))).name;
            }
            public static String weighed(long weight) {
                return ((Thing) Reg.later(REG, "mine:weighed", weight > 2 ? weight : 2L, new Thing(new Props()))).name;
            }
            public static String unhooked() {
                return ((Thing) Reg.other(REG, "mine:other", new Thing(new Props().setId("mine:set")))).name;
            }
            public static String stored() {
                String id = id("mine", "kept");
                Thing first = new Thing(new Props().setId("mine:first"));
                Object pair = new Object[] { id, Reg.put(REG, id, new Thing(new Props())) };
                return ((Thing) ((Object[]) pair)[1]).name + "," + first.name;
            }
            static Thing pair(Object inner, Thing outer) {
                return new Thing(new Props().setId(((Thing) inner).name + "+" + outer.name));
            }
            public static String nested() {
                return ((Thing) Reg.put(REG, "mine:outer", pair(Reg.put(REG, "mine:inner", new Thing(new Props())), new Thing(new Props())))).name;
            }
        }
        """;

    static final String STANDIN_PROPS = """
        package mmt.standin.net.minecraft.v9;
        public final class Props {
            public static final ThreadLocal MAKING = new ThreadLocal();
            private Props() {}
            public static net.minecraft.v9.Props init() {
                net.minecraft.v9.Props props = new net.minecraft.v9.Props();
                Object id = MAKING.get();
                return id == null ? props : props.setId((String) id);
            }
        }
        """;

    static final String STANDIN_REG_PART = """
        package mmt.standin.net.minecraft.v9;
        public final class Reg$Loader {
            private Reg$Loader() {}
            public static void put$before(net.minecraft.v9.Reg registry, String id) {
                Props.MAKING.set(id);
            }
            public static Object put(net.minecraft.v9.Reg registry, String id, Object value) {
                try {
                    return net.minecraft.v9.Reg.put(registry, id, value);
                } finally {
                    Props.MAKING.remove();
                }
            }
            public static void later$before(net.minecraft.v9.Reg registry, String id) {
                Props.MAKING.set(id);
            }
            public static Object later(net.minecraft.v9.Reg registry, String id, long weight, Object value) {
                try {
                    return net.minecraft.v9.Reg.later(registry, id, weight, value);
                } finally {
                    Props.MAKING.remove();
                }
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/key-first-test").resolve("key-first"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"),
            Map.of("net/minecraft/v9/Thing.java", OLDER_THING, "net/minecraft/v9/Props.java", PROPS, "net/minecraft/v9/Reg.java", REG), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"),
            Map.of("net/minecraft/v9/Thing.java", NEWER_THING, "net/minecraft/v9/Props.java", PROPS, "net/minecraft/v9/Reg.java", REG), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n9/Mine.java", MOD), scratch.resolve("older/classes"));

        GameDiff.Snap a = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");
        // The shared folder stands in for Props; the loader's folder adds to Reg in a part of its own.
        Path shared = scratch.resolve("standins/1.0-2.0");
        Path loader = scratch.resolve("standins/1.0-2.0.fabric");
        Files.createDirectories(shared.resolve("net/minecraft/v9"));
        Files.createDirectories(loader.resolve("net/minecraft/v9"));
        Files.writeString(shared.resolve("net/minecraft/v9/Props.java"), STANDIN_PROPS);
        Files.writeString(loader.resolve("net/minecraft/v9/Reg$Loader.java"), STANDIN_REG_PART);

        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"n9\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8));

        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        port.standIn.standins(List.of(shared, loader));
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "key-first.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "the mod links against 2.0 with the stand-ins: " + unlinked);

        ClassLoader classes = JarPortBackStandinTest.load(newer, ported);
        JarPortTest.expect(run(classes, "constant").equals("mine:rock"), "a constant id reaches the properties made after it: " + run(classes, "constant"));
        JarPortTest.expect(run(classes, "called").equals("mine:pebble"), "an id from a call taking arguments of its own: " + run(classes, "called"));
        JarPortTest.expect(run(classes, "chosen", true).equals("mine:boulder") && run(classes, "chosen", false).equals("mine:stone"),
            "an id a ternary chose, on both ways: " + run(classes, "chosen", true) + ", " + run(classes, "chosen", false));
        JarPortTest.expect(run(classes, "either", true).equals("mine:either") && run(classes, "either", false).equals("mine:own"),
            "a thing a ternary makes, on both ways (properties given their own id keep it): " + run(classes, "either", true) + ", " + run(classes, "either", false));
        JarPortTest.expect(run(classes, "weighed", 5L).equals("mine:weighed"), "a long worked out between the id and the thing: " + run(classes, "weighed", 5L));
        JarPortTest.expect(run(classes, "unhooked").equals("mine:set"), "a call no hook fits is left as it was: " + run(classes, "unhooked"));
        // The id is made, kept in a local, then loaded twice (once for an array, once for the call): the hook goes after
        // the second load, not after the call that made it (a Fabric mod's helper that stopped verifying).
        JarPortTest.expect(run(classes, "stored").equals("mine:kept,mine:first"), "an id loaded from a local: " + run(classes, "stored"));

        // Shared stand-in folder (no .fabric part) works identically on NeoForge and Fabric, and nested calls restore the outer key.
        sharedAcrossLoaders(scratch, older, newer, mod, a, b, map);
        JarPortTest.finish("JarPortKeyFirstTest");
    }

    static final String STANDIN_REG_SHARED = """
        package mmt.standin.net.minecraft.v9;
        import java.util.ArrayDeque;
        public final class Reg {
            private static final Object NONE = new Object();
            private static final ThreadLocal PREVIOUS = ThreadLocal.withInitial(ArrayDeque::new);
            private Reg() {}
            public static void put$before(net.minecraft.v9.Reg registry, String id) {
                ArrayDeque stack = (ArrayDeque) PREVIOUS.get();
                Object was = Props.MAKING.get();
                stack.push(was == null ? NONE : was);
                Props.MAKING.set(id);
            }
            public static Object put(net.minecraft.v9.Reg registry, String id, Object value) {
                try {
                    return net.minecraft.v9.Reg.put(registry, id, value);
                } finally {
                    ArrayDeque stack = (ArrayDeque) PREVIOUS.get();
                    if (!stack.isEmpty()) {
                        Object was = stack.pop();
                        if (was == NONE) {
                            Props.MAKING.remove();
                        } else {
                            Props.MAKING.set(was);
                        }
                    }
                }
            }
            public static void later$before(net.minecraft.v9.Reg registry, String id) {
                put$before(registry, id);
            }
            public static Object later(net.minecraft.v9.Reg registry, String id, long weight, Object value) {
                try {
                    return net.minecraft.v9.Reg.later(registry, id, weight, value);
                } finally {
                    ArrayDeque stack = (ArrayDeque) PREVIOUS.get();
                    if (!stack.isEmpty()) {
                        Object was = stack.pop();
                        if (was == NONE) {
                            Props.MAKING.remove();
                        } else {
                            Props.MAKING.set(was);
                        }
                    }
                }
            }
        }
        """;

    static void sharedAcrossLoaders(Path scratch, Map<String, byte[]> older, Map<String, byte[]> newer, Map<String, byte[]> mod,
        GameDiff.Snap a, GameDiff.Snap b, Path map) throws Exception {
        Path shared = scratch.resolve("shared-standins/1.0-2.0");
        Files.createDirectories(shared.resolve("net/minecraft/v9"));
        Files.writeString(shared.resolve("net/minecraft/v9/Props.java"), STANDIN_PROPS);
        Files.writeString(shared.resolve("net/minecraft/v9/Reg.java"), STANDIN_REG_SHARED);

        for (String loaderName : List.of("fabric", "neoforge")) {
            Map<String, byte[]> files = new HashMap<>();
            mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
            if (loaderName.equals("fabric")) {
                files.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"n9\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8));
            } else {
                files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\nloaderVersion=\"[4,)\"\n[[mods]]\nmodId=\"n9\"\nversion=\"1\"\n".getBytes(StandardCharsets.UTF_8));
            }
            JarPort port = new JarPort(a, b, map);
            port.loader = loaderName;
            port.oldCode = new GameCode(older::get, null, older);
            port.newCode = new GameCode(newer::get, null, newer);
            port.standIn.standins(List.of(shared));
            List<Map<String, Object>> runs = new ArrayList<>();
            Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "key-first-" + loaderName + ".jar", runs));
            List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
            JarPortTest.expect(unlinked.isEmpty(), loaderName + " links with shared Reg stand-in: " + unlinked);
            ClassLoader classes = JarPortBackStandinTest.load(newer, ported);
            JarPortTest.expect(run(classes, "constant").equals("mine:rock"), loaderName + " direct Reg.put gets id: " + run(classes, "constant"));
            JarPortTest.expect(run(classes, "nested").equals("mine:inner+mine:outer"),
                loaderName + " nested Reg.put restores outer id: " + run(classes, "nested"));
        }

        // Verify the real 1.21.1-1.21.2 stand-in exposes register$before in the shared folder (not Fabric-only).
        Path realShared = Path.of("knowledge/standins/1.21.1-1.21.2/net/minecraft/core/Registry.java");
        Path oldFabric = Path.of("knowledge/standins/1.21.1-1.21.2.fabric/net/minecraft/core/Registry$Fabric.java");
        if (Files.isRegularFile(realShared)) {
            String src = Files.readString(realShared, StandardCharsets.UTF_8);
            JarPortTest.expect(src.contains("register$before") && src.contains("registerForHolder$before") && !Files.exists(oldFabric),
                "1.21.1-1.21.2 shared Registry stand-in carries register$before and Registry$Fabric is retired");
        }
    }

    static String run(ClassLoader classes, String method, Object... args) {
        try {
            Class<?>[] types = Arrays.stream(args).map(x -> x instanceof Boolean ? boolean.class : x instanceof Long ? long.class : x.getClass()).toArray(Class<?>[]::new);
            return String.valueOf(classes.loadClass("n9.Mine").getMethod(method, types).invoke(null, args));
        } catch (ReflectiveOperationException | LinkageError failed) {
            return "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
    }
}
