import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * A mod class extending a kept game class that the update both reshaped (its constructor) and gave a new abstract method
 * (1.21.2's RecipeProvider: (HolderLookup.Provider, RecipeOutput) and abstract buildRecipes()) is extended through the
 * class's stand-in, so the stand-in's own body for the new method is what the class inherits: the class links and the
 * JVM runs the method. A stand-in that does not write the new method (Loader) leaves it reported, as before.
 */
final class JarPortAbstractStandinTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args[0]));
        GameDiff.Snap a = new GameDiff.Snap("1.0"), b = new GameDiff.Snap("2.0");
        b.loaderVersion = "2.0.1";
        JarPortTest.snap(a, "s12/Provider", Opcodes.ACC_ABSTRACT, null, "<init>(I)V", "size()I");
        JarPortTest.snap(b, "s12/Provider", Opcodes.ACC_ABSTRACT, null, "<init>(J)V", "size()I", "build()I");
        b.classes.get("s12/Provider").methods.get("build()I").flags |= Opcodes.ACC_ABSTRACT;
        JarPortTest.snap(a, "s12/Loader", Opcodes.ACC_ABSTRACT, null, "<init>(I)V");
        JarPortTest.snap(b, "s12/Loader", Opcodes.ACC_ABSTRACT, null, "<init>(J)V", "reload()V");
        b.classes.get("s12/Loader").methods.get("reload()V").flags |= Opcodes.ACC_ABSTRACT;

        Path book = Files.createDirectories(scratch.resolve("abstract-standin-kb")).resolve("fixes.json");
        Files.writeString(book, "{\"rules\": []}");
        JarPortStandinTest.write(scratch.resolve("abstract-standin-kb/standins/1.0-2.0/s12/Provider.java"), """
            package mmt.standin.s12;
            public abstract class Provider extends s12.Provider {
                public Provider(int size) {
                    super((long) size);
                }
                @Override
                public int build() {
                    return 40;
                }
            }
            """);
        JarPortStandinTest.write(scratch.resolve("abstract-standin-kb/standins/1.0-2.0/s12/Loader.java"), """
            package mmt.standin.s12;
            public abstract class Loader extends s12.Loader {
                public Loader(int size) {
                    super((long) size);
                }
            }
            """);
        Path map = scratch.resolve("route-abstract-standin.json");
        Files.writeString(map, "{\"classes\": []}");
        JarPort port = new JarPort(a, b, map);
        port.fixes(book);

        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(Map.of(
            "n12/MyProvider.class", myProvider(),
            "n12/MyLoader.class", JarPortStandinTest.end(subclass("n12/MyLoader", "s12/Loader")),
            "META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"n12\"\n".getBytes(StandardCharsets.UTF_8))), "abstract-standin.jar", runs));
        List<String> unlinked = runs.stream().flatMap(r -> Json.array(r.get("unlinked")).stream()).map(String::valueOf).toList();
        JarPortTest.expect(unlinked.stream().noneMatch(u -> u.contains("MyProvider")),
            "a subclass whose stand-in superclass writes the abstract method the update added links: " + unlinked);
        JarPortTest.expect(unlinked.contains("abstract method not written: s12.Loader.reload()V (in n12.MyLoader)"),
            "a subclass whose stand-in superclass does not write the abstract method the update added stays reported: " + unlinked);

        Map<String, byte[]> classes = new HashMap<>(Map.of("s12/Provider", provider()));
        Map<String, byte[]> all = new HashMap<>(ported);
        all.putAll(JarPortStandinTest.types(ported, false));
        for (var e : all.entrySet()) {
            if (e.getKey().endsWith(".class")) {
                classes.put(e.getKey().substring(0, e.getKey().length() - 6), e.getValue());
            }
        }
        String trace;
        try {
            Class<?> mine = JarPortStandinTest.loader(classes).loadClass("n12.MyProvider");
            trace = mine.getSuperclass().getName() + " " + mine.getMethod("run").invoke(null);
        } catch (ReflectiveOperationException | LinkageError failed) {
            trace = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(trace.matches("mmt\\.standin\\.[mu][0-9a-f]+\\.s12\\.Provider 43"),
            "the JVM verifies the subclass and runs the stand-in's body for the new abstract method: " + trace);
        JarPortTest.finish("JarPortAbstractStandinTest");
    }

    /** class NAME extends SUP, written for 1.0: NAME() { super(3); } */
    static ClassWriter subclass(String name, String sup) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        w.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, name, null, sup, null);
        MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitInsn(Opcodes.ICONST_3);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, sup, "<init>", "(I)V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        return w;
    }

    /** class MyProvider extends Provider, written for 1.0: static int run() { Provider p = new MyProvider(); return p.build() + p.size(); } */
    static byte[] myProvider() {
        ClassWriter w = subclass("n12/MyProvider", "s12/Provider");
        MethodVisitor run = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "()I", null, null);
        run.visitCode();
        run.visitTypeInsn(Opcodes.NEW, "n12/MyProvider");
        run.visitInsn(Opcodes.DUP);
        run.visitMethodInsn(Opcodes.INVOKESPECIAL, "n12/MyProvider", "<init>", "()V", false);
        run.visitVarInsn(Opcodes.ASTORE, 0);
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "n12/MyProvider", "build", "()I", false);
        run.visitVarInsn(Opcodes.ALOAD, 0);
        run.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "s12/Provider", "size", "()I", false);
        run.visitInsn(Opcodes.IADD);
        run.visitInsn(Opcodes.IRETURN);
        run.visitMaxs(0, 0);
        return JarPortStandinTest.end(w);
    }

    /** The new release's Provider: Provider(long), int size() { return 3; }, abstract int build(). */
    static byte[] provider() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "s12/Provider", null, "java/lang/Object", null);
        MethodVisitor init = w.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "(J)V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        MethodVisitor size = w.visitMethod(Opcodes.ACC_PUBLIC, "size", "()I", null, null);
        size.visitCode();
        size.visitInsn(Opcodes.ICONST_3);
        size.visitInsn(Opcodes.IRETURN);
        size.visitMaxs(0, 0);
        w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "build", "()I", null, null).visitEnd();
        return JarPortStandinTest.end(w);
    }
}
