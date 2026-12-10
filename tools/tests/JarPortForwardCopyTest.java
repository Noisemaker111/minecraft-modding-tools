import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * A port forward, where the mod calls game methods the newer release dropped. Release 2.0 dropped Box.doubled(), the
 * static Box.of, Box.label() (through a private method both releases keep) and Box.renamedUse() (through width(), which
 * 2.0 renamed breadth()), whose code uses only what 2.0 has: ported from 1.0 to 2.0, the jar carries copies of 1.0's own
 * code for them, the copy of renamedUse() ported through the route to call breadth(), and the ported mod runs on 2.0's
 * real classes (the JVM verifies every class it loads). Where the port has its own answer it keeps it: routed() follows
 * the route to measure(), ruled() a rule. What the newer release still has in another shape is the game's own method
 * now, which a copy would fork the mod off: count(), which returns nothing in 2.0, is the port's to answer, and shifted(int),
 * which the route moves to shift(String), stays a break for a rule to answer. What has no form on 2.0 stays a break: legacy() reads a field 2.0 dropped,
 * fresh() calls a constructor 2.0 dropped, Big.up() makes a super call, and spun() is overridden by the game's Big (a copy
 * of Box's code would answer for Big's wrongly). The game's classes are compiled here, in both releases, from source.
 */
final class JarPortForwardCopyTest {

    static final String OLDER_BOX = """
        package net.minecraft.c9;
        public class Box {
            public final String text;
            public int oldCount;
            public Box(String text) {
                this.text = text;
            }
            public Box(int n) {
                this.text = "#" + n;
            }
            public int size() {
                return text.length();
            }
            public int doubled() {
                return size() * 2;
            }
            public static Box of(String a, String b) {
                return new Box(a + "+" + b);
            }
            public String label() {
                return tag() + "!";
            }
            private String tag() {
                return "#" + text;
            }
            public int width() {
                return 3;
            }
            public int renamedUse() {
                return width() + 1;
            }
            public int routed() {
                return size() + 1;
            }
            public int shifted(int n) {
                return size() + n;
            }
            public int count() {
                return size() + 2;
            }
            public int ruled() {
                return size() + 40;
            }
            public int legacy() {
                return oldCount;
            }
            public static Box fresh() {
                return new Box(7);
            }
            public int spun() {
                return 1;
            }
        }
        """;

    static final String OLDER_BIG = """
        package net.minecraft.c9;
        public class Big extends Box {
            public Big(String text) {
                super(text);
            }
            @Override
            public int spun() {
                return 2;
            }
            public int up() {
                return super.size() + 1;
            }
        }
        """;

    static final String NEWER_BOX = """
        package net.minecraft.c9;
        public class Box {
            public final String text;
            public Box(String text) {
                this.text = text;
            }
            public int size() {
                return text.length();
            }
            private String tag() {
                return "#" + text;
            }
            public int breadth() {
                return 3;
            }
            public int measure() {
                return size() + 1;
            }
            public int shift(String n) {
                return size() + n.length();
            }
            public void count() {
            }
            public int ruledNew() {
                return size() + 40;
            }
        }
        """;

    static final String NEWER_BIG = """
        package net.minecraft.c9;
        public class Big extends Box {
            public Big(String text) {
                super(text);
            }
        }
        """;

    static final String MOD = """
        package n9;
        import net.minecraft.c9.Big;
        import net.minecraft.c9.Box;
        public class Mod {
            public static int doubled(Box box) {
                return box.doubled();
            }
            public static String make(String a, String b) {
                return Box.of(a, b).text;
            }
            public static String label(Box box) {
                return box.label();
            }
            public static int renamedUse(Box box) {
                return box.renamedUse();
            }
            public static int routed(Box box) {
                return box.routed();
            }
            public static int shifted(Box box) {
                return box.shifted(3);
            }
            public static int count(Box box) {
                return box.count();
            }
            public static int ruled(Box box) {
                return box.ruled();
            }
            public static int legacy(Box box) {
                return box.legacy();
            }
            public static Box fresh() {
                return Box.fresh();
            }
            public static int spun(Box box) {
                return box.spun();
            }
            public static int up(Big big) {
                return big.up();
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]).resolve("forward-copy"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of("net/minecraft/c9/Box.java", OLDER_BOX, "net/minecraft/c9/Big.java", OLDER_BIG), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of("net/minecraft/c9/Box.java", NEWER_BOX, "net/minecraft/c9/Big.java", NEWER_BIG), null);
        Map<String, byte[]> mod = JarPortBackTest.compile(scratch.resolve("mod"), Map.of("n9/Mod.java", MOD), scratch.resolve("older/classes"));

        GameDiff.Snap a = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        b.loaderVersion = "2.0.1";
        Path map = scratch.resolve("route.json");
        Files.writeString(map, """
            {"methods": [{"owner": "net.minecraft.c9.Box", "from": "routed", "desc": "()I", "to": "measure", "newDesc": "()I"},
                         {"owner": "net.minecraft.c9.Box", "from": "width", "desc": "()I", "to": "breadth", "newDesc": "()I"},
                         {"owner": "net.minecraft.c9.Box", "from": "shifted", "desc": "(I)I", "to": "shift", "newDesc": "(Ljava/lang/String;)I"}]}
            """);
        Path book = Files.createDirectories(scratch.resolve("kb")).resolve("fixes.json");
        Files.writeString(book, """
            {"rules": [{"id": "ruled", "jump": "1.0 -> 2.0", "inClass": {"net.minecraft.c9.Box.ruled()": "$0.ruledNew()"}}]}
            """);
        JarPort port = new JarPort(a, b, map);
        port.fixes(book);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);

        Map<String, byte[]> files = new HashMap<>();
        mod.forEach((name, bytes) -> files.put(name + ".class", bytes));
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"n9\"\n".getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(files), "forward.jar", runs));
        Map<String, Object> run = runs.get(runs.size() - 1);
        List<String> unlinked = Json.array(run.get("unlinked")).stream().map(String::valueOf).sorted().toList();
        JarPortTest.expect(unlinked.equals(List.of("call: net.minecraft.c9.Big.up()I", "call: net.minecraft.c9.Box.count()I", "call: net.minecraft.c9.Box.fresh()Lnet/minecraft/c9/Box;",
            "call: net.minecraft.c9.Box.legacy()I", "call: net.minecraft.c9.Box.shifted(I)I", "call: net.minecraft.c9.Box.spun()I")),
            "what 2.0 dropped whose 1.0 code uses only 2.0 links; a dropped field, constructor or super call, a method the game overrides, and one the route moves to another shape, stay breaks: " + unlinked);

        List<String> copiedFor = Json.object(run.get("changed")).keySet().stream().filter(k -> k.startsWith("older game code copied for: ")).toList();
        JarPortTest.expect(copiedFor.equals(List.of("older game code copied for: [net.minecraft.c9.Box.doubled()I, net.minecraft.c9.Box.label()Ljava.lang.String;, "
            + "net.minecraft.c9.Box.of(Ljava.lang.String;Ljava.lang.String;)Lnet.minecraft.c9.Box;, net.minecraft.c9.Box.renamedUse()I]")),
            "copies only where the port has no answer of its own (routed() follows the route, ruled() the rule; shifted() became shift(String), the game's own): " + copiedFor);
        List<String> carried = ported.keySet().stream().filter(n -> n.startsWith("mmt/standin/")).sorted().toList();
        String home = port.newerCode.copiedHome("forward.jar") + "net/minecraft/c9/Box.class";
        JarPortTest.expect(carried.equals(List.of(home)), "the copies are carried in one class under the jar's own package: " + carried);
        String copies = new String(ported.get(home), StandardCharsets.ISO_8859_1);
        JarPortTest.expect(copies.contains("breadth") && !copies.contains("width") && !copies.contains("routed") && !copies.contains("ruled"),
            "the copy of renamedUse() is ported through the route to breadth(); nothing is copied for routed() or ruled()");
        String opened = new String(ported.getOrDefault("META-INF/accesstransformer.cfg", new byte[0]), StandardCharsets.UTF_8);
        JarPortTest.expect(opened.contains("net.minecraft.c9.Box tag()Ljava/lang/String;"), "the private method label()'s copy calls is opened to the mod: " + opened);
        String modNow = new String(ported.get("n9/Mod.class"), StandardCharsets.ISO_8859_1);
        JarPortTest.expect(modNow.contains("measure") && modNow.contains("ruledNew"), "routed() and ruled() keep the port's own answers");

        // 2.0's real classes, with tag() opened as the access transformer asks, and the ported jar: the JVM verifies each class it defines.
        Map<String, byte[]> classes = new HashMap<>(newer);
        classes.put("net/minecraft/c9/Box", JarPortBackTest.compile(scratch.resolve("opened"), Map.of("net/minecraft/c9/Box.java", NEWER_BOX.replace("private String tag", "public String tag")), null)
            .get("net/minecraft/c9/Box"));
        for (var e : ported.entrySet()) {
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
        String trace;
        try {
            Class<?> m = loader.loadClass("n9.Mod"), box = loader.loadClass("net.minecraft.c9.Box");
            Object five = box.getConstructor(String.class).newInstance("abcde");
            trace = m.getMethod("doubled", box).invoke(null, five) + ";" + m.getMethod("make", String.class, String.class).invoke(null, "a", "b")
                + ";" + m.getMethod("label", box).invoke(null, five) + ";" + m.getMethod("renamedUse", box).invoke(null, five)
                + ";" + m.getMethod("routed", box).invoke(null, five) + ";" + m.getMethod("ruled", box).invoke(null, five);
        } catch (ReflectiveOperationException | LinkageError failed) {
            trace = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(trace.equals("10;a+b;#abcde!;4;6;45"),
            "the ported mod runs 1.0's code on 2.0: an instance method, a static one, a private call and a renamed call inside a copy: " + trace);

        // A jar that calls nothing 2.0 dropped is ported once and carries no copies.
        List<Map<String, Object>> plain = new ArrayList<>();
        port.port(JarPortTest.jar(Map.of("n9/Plain.class", plainClass())), "plain.jar", plain);
        JarPortTest.expect(Json.object(plain.get(plain.size() - 1).get("changed")).keySet().stream().noneMatch(k -> k.contains("game code copied")),
            "a jar that calls nothing the newer release dropped carries no copies");
        JarPortTest.finish("JarPortForwardCopyTest");
    }

    /** A mod class calling only what both releases have. */
    static byte[] plainClass() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "n9/Plain", null, "java/lang/Object", null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "size", "(Lnet/minecraft/c9/Box;)I", null, null);
        m.visitCode();
        m.visitVarInsn(Opcodes.ALOAD, 0);
        m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "net/minecraft/c9/Box", "size", "()I", false);
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }
}
