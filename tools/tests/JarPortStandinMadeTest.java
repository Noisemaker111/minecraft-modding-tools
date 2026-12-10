import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * A stand-in's init answering new X() where X's constructor still links, as 1.21.1's new Item.Properties() on 1.21.2.
 * Release 2.0's Thing(Props) needs the registry id in its properties ("id not set" without one), as 1.21.2's Item and
 * Block constructors do; 1.0's took none. The mod makes its thing in the supplier it hands Reg.make(id, supplier), as
 * NeoForge's DeferredRegister.register calls it. The stand-ins (knowledge/standins/1.0-2.0/) run that supplier while the
 * id is known (Reg.make) and give the properties made then that id (Props.init): ported to 2.0, the mod's thing is made.
 */
final class JarPortStandinMadeTest {

    static final String OLDER_THING = """
        package net.minecraft.v8;
        public class Thing {
            public final String name;
            public Thing(Props props) {
                name = "old";
            }
        }
        """;

    static final String NEWER_THING = """
        package net.minecraft.v8;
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
        package net.minecraft.v8;
        public class Props {
            public String id;
            public Props setId(String id) {
                this.id = id;
                return this;
            }
        }
        """;

    static final String REG = """
        package net.minecraft.v8;
        public class Reg {
            public static Object make(String id, java.util.function.Supplier supplier) {
                return supplier.get();
            }
        }
        """;

    static final String MOD = """
        package n8;
        import net.minecraft.v8.Props;
        import net.minecraft.v8.Reg;
        import net.minecraft.v8.Thing;
        public class Mine {
            public static String made() {
                return ((Thing) Reg.make("mine:rock", () -> new Thing(new Props()))).name;
            }
        }
        """;

    static final String STANDIN_REG = """
        package mmt.standin.net.minecraft.v8;
        public final class Reg {
            private Reg() {}
            public static Object make(String id, java.util.function.Supplier supplier) {
                Object was = Props.MAKING.get();
                Props.MAKING.set(id);
                try {
                    return net.minecraft.v8.Reg.make(id, supplier);
                } finally {
                    Props.MAKING.set(was);
                }
            }
        }
        """;

    static final String STANDIN_PROPS = """
        package mmt.standin.net.minecraft.v8;
        public final class Props {
            public static final ThreadLocal MAKING = new ThreadLocal();
            private Props() {}
            public static net.minecraft.v8.Props init() {
                net.minecraft.v8.Props props = new net.minecraft.v8.Props();
                Object id = MAKING.get();
                return id == null ? props : props.setId((String) id);
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/standin-made-test").resolve("standin-made"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"),
            Map.of("net/minecraft/v8/Thing.java", OLDER_THING, "net/minecraft/v8/Props.java", PROPS, "net/minecraft/v8/Reg.java", REG), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"),
            Map.of("net/minecraft/v8/Thing.java", NEWER_THING, "net/minecraft/v8/Props.java", PROPS, "net/minecraft/v8/Reg.java", REG), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n8/Mine.java", MOD), scratch.resolve("older/classes"));

        GameDiff.Snap a = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");
        Path standins = scratch.resolve("standins/1.0-2.0/net/minecraft/v8");
        Files.createDirectories(standins);
        Files.writeString(standins.resolve("Reg.java"), STANDIN_REG);
        Files.writeString(standins.resolve("Props.java"), STANDIN_PROPS);

        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"n8\"\n".getBytes(StandardCharsets.UTF_8));

        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        port.standIn.standins(List.of(scratch.resolve("standins/1.0-2.0")));
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "standin-made.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "the mod links against 2.0 with the stand-ins: " + unlinked);

        ClassLoader loader = JarPortBackStandinTest.load(newer, ported);
        String made;
        try {
            made = String.valueOf(loader.loadClass("n8.Mine").getMethod("made").invoke(null));
        } catch (ReflectiveOperationException | LinkageError failed) {
            made = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(made.equals("mine:rock"), "new Props() in the supplier is the stand-in's, given the id Reg.make is making, so 2.0's Thing is made: " + made);
        JarPortTest.finish("JarPortStandinMadeTest");
    }
}
