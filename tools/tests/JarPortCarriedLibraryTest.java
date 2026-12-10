import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * A library the old release runs with and the new one does not list, carried in the ports that use it. 1.19.3 brought
 * JOML; a 1.20.1 mod ported back to 1.19.2 that names a JOML class linked (the port counts the old release's library as
 * there) but would stop at run time, since 1.19.2 runs without JOML. Here com/l9/math (l9/math/Vec) is listed by the old
 * release only: the mod naming it gets the library's own jar nested, with the Fabric metadata the loader needs to load
 * it once however many mods carry it, and a mod that names none gets nothing.
 */
final class JarPortCarriedLibraryTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/carried-library-test"));
        Path lib = scratch.resolve("lib-math-1.2.jar");
        Files.write(lib, JarPortTest.jar(Map.of("l9/math/Vec.class", plain("l9/math/Vec"))));
        GameDiff.Snap a = new GameDiff.Snap("2.0"), b = new GameDiff.Snap("1.0");
        a.classes.libraries(List.of(new GameDiff.Library("com/l9/math", lib)));
        Path map = scratch.resolve("route-carried.json");
        Files.writeString(map, "{}");
        JarPort port = new JarPort(a, b, map);

        List<Map<String, Object>> runs = new ArrayList<>();
        byte[] used = port.port(JarPortTest.jar(Map.of("fabric.mod.json", meta("user"), "n14/User.class", user())), "user.jar", runs);
        Map<String, byte[]> out = JarPortTest.entries(used);
        String nested = "META-INF/jars/mmt-library-math-1.2.jar";
        JarPortTest.expect(out.containsKey(nested), "a mod naming a library the new release lacks carries that library's jar: " + out.keySet());
        String fmj = new String(out.get("fabric.mod.json"), StandardCharsets.UTF_8);
        JarPortTest.expect(fmj.contains("\"" + nested + "\""), "the mod's metadata lists the carried jar, or the loader never loads it: " + fmj);
        if (out.containsKey(nested)) {
            Map<String, byte[]> inner = JarPortTest.entries(out.get(nested));
            JarPortTest.expect(inner.containsKey("l9/math/Vec.class"), "the carried jar holds the library's classes: " + inner.keySet());
            String innerMeta = inner.containsKey("fabric.mod.json") ? new String(inner.get("fabric.mod.json"), StandardCharsets.UTF_8) : "";
            JarPortTest.expect(innerMeta.contains("\"com_l9_math\"") && innerMeta.contains("\"1.2\""),
                "the carried jar is a mod by the library's group, name and version, so the loader keeps one copy: " + innerMeta);
        }
        JarPortTest.expect(Json.array(runs.get(0).get("unlinked")).isEmpty(), "the library's classes link: " + runs.get(0).get("unlinked"));

        runs.clear();
        byte[] plainMod = port.port(JarPortTest.jar(Map.of("fabric.mod.json", meta("plain"), "n14/Plain.class", plain("n14/Plain"))), "plain.jar", runs);
        Map<String, byte[]> plainOut = JarPortTest.entries(plainMod);
        JarPortTest.expect(plainOut.keySet().stream().noneMatch(n -> n.startsWith("META-INF/jars/mmt-library-")),
            "a mod naming no carried library carries none: " + plainOut.keySet());

        runs.clear();
        byte[] again = port.port(used, "user-again.jar", runs);
        long copies = JarPortTest.entries(again).keySet().stream().filter(n -> n.startsWith("META-INF/jars/mmt-library-")).count();
        String againMeta = new String(JarPortTest.entries(again).get("fabric.mod.json"), StandardCharsets.UTF_8);
        JarPortTest.expect(copies == 1 && againMeta.indexOf(nested) == againMeta.lastIndexOf(nested),
            "a port across a further update keeps the one carried jar it has: " + copies + " " + againMeta);
        if (JarPortTest.failures > 0) {
            throw new AssertionError(JarPortTest.failures + " check(s) failed");
        }
        System.out.println("jar-port: carried libraries checked");
    }

    static byte[] meta(String id) {
        return ("{\"schemaVersion\": 1, \"id\": \"" + id + "\", \"version\": \"1\"}").getBytes(StandardCharsets.UTF_8);
    }

    static byte[] plain(String name) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null, "java/lang/Object", null);
        w.visitEnd();
        return w.toByteArray();
    }

    /** A mod class that makes the library's class. */
    static byte[] user() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "n14/User", null, "java/lang/Object", null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "make", "()Ljava/lang/Object;", null, null);
        m.visitCode();
        m.visitTypeInsn(Opcodes.NEW, "l9/math/Vec");
        m.visitInsn(Opcodes.DUP);
        m.visitMethodInsn(Opcodes.INVOKESPECIAL, "l9/math/Vec", "<init>", "()V", false);
        m.visitInsn(Opcodes.ARETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }
}
