import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * An injector into a target method the update moved up to a superclass (1.20.2's ServerGamePacketListenerImpl.send went
 * to ServerCommonPacketListenerImpl): a call still links, but Mixin injects only into methods the target declares itself.
 * Release 1.0's u9.Impl declares send(int, long) and tick(); 2.0 moves send to its superclass u9.Base. The mixin of
 * Impl injects into both. Ported, the mixin declares send again as an override calling Base's, which Mixin merges into
 * Impl: merged here as Mixin does (the method copied into Impl), Impl declares send, and a call on it reaches Base's
 * with its arguments. tick, still Impl's own, gets no override.
 */
final class JarPortMixinUpTest {

    static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";

    static final String OLDER = """
        package net.minecraft.u9;
        public class Base {
            public String sent = "";
        }
        """;

    static final String OLDER_IMPL = """
        package net.minecraft.u9;
        public class Impl extends Base {
            public void send(int packet, long when) {
                sent += packet + "@" + when;
            }
            public void tick() {
            }
        }
        """;

    static final String NEWER = """
        package net.minecraft.u9;
        public class Base {
            public String sent = "";
            public void send(int packet, long when) {
                sent += packet + "@" + when;
            }
        }
        """;

    static final String NEWER_IMPL = """
        package net.minecraft.u9;
        public class Impl extends Base {
            public void tick() {
            }
        }
        """;

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/mixin-up-test").resolve("mixin-up"));
        Map<String, byte[]> older = JarPortBackTest.compile(scratch.resolve("older"), Map.of("net/minecraft/u9/Base.java", OLDER, "net/minecraft/u9/Impl.java", OLDER_IMPL), null);
        Map<String, byte[]> newer = JarPortBackTest.compile(scratch.resolve("newer"), Map.of("net/minecraft/u9/Base.java", NEWER, "net/minecraft/u9/Impl.java", NEWER_IMPL), null);
        GameDiff.Snap a = GameDiff.read("1.0", new ArrayList<>(older.values()), null, null);
        GameDiff.Snap b = GameDiff.read("2.0", new ArrayList<>(newer.values()), null, null);
        Path map = scratch.resolve("route.json");
        Files.writeString(map, "{}");

        JarPort port = new JarPort(a, b, map);
        port.oldCode = new GameCode(older::get, null, older);
        port.newCode = new GameCode(newer::get, null, newer);
        List<Map<String, Object>> runs = new ArrayList<>();
        Map<String, byte[]> ported = JarPortTest.entries(port.port(JarPortTest.jar(Map.of(
            "m9/ImplMixin.class", mixin(),
            "m9.mixins.json", "{\"package\": \"m9\", \"mixins\": [\"ImplMixin\"], \"injectors\": {\"defaultRequire\": 1}}".getBytes(StandardCharsets.UTF_8),
            "fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"m9\",\"version\":\"1\"}".getBytes(StandardCharsets.UTF_8))),
            "mixin-up.jar", runs));
        List<String> unlinked = Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
        JarPortTest.expect(unlinked.isEmpty(), "nothing is reported: " + unlinked);
        Map<String, String> members = JarPortTest.members(ported.get("m9/ImplMixin.class"));
        JarPortTest.expect(members.containsKey("method send(IJ)V") && members.get("method send(IJ)V").contains("call net/minecraft/u9/Base.send(IJ)V"),
            "the mixin declares send again, calling Base's: " + members + " (changed " + runs.get(0).get("changed") + ")");
        JarPortTest.expect(!members.containsKey("method tick()V"), "tick, which Impl still declares, gets no override: " + members);

        // Merged as Mixin merges a mixin's own methods: copied into the target.
        Map<String, byte[]> game = new HashMap<>(newer);
        game.put("net/minecraft/u9/Impl", merge(newer.get("net/minecraft/u9/Impl"), ported.get("m9/ImplMixin.class"), "send", "(IJ)V"));
        ClassLoader loader = JarPortBackStandinTest.load(game, Map.of());
        String sent;
        try {
            Class<?> impl = loader.loadClass("net.minecraft.u9.Impl");
            Object o = impl.getConstructor().newInstance();
            impl.getDeclaredMethod("send", int.class, long.class).invoke(o, 7, 9L);
            sent = String.valueOf(impl.getField("sent").get(o));
        } catch (ReflectiveOperationException | LinkageError failed) {
            sent = "failed: " + (failed.getCause() == null ? failed : failed.getCause());
        }
        JarPortTest.expect(sent.equals("7@9"), "Impl declares send once merged, and it reaches Base's with its arguments: " + sent);
        JarPortTest.finish("JarPortMixinUpTest");
    }

    /** The mixin of Impl: an @Inject at the head of send(int, long), and one into tick(). */
    static byte[] mixin() {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "m9/ImplMixin", null, "java/lang/Object", null);
        AnnotationVisitor t = w.visitAnnotation("Lorg/spongepowered/asm/mixin/Mixin;", false);
        AnnotationVisitor value = t.visitArray("value");
        value.visit(null, Type.getObjectType("net/minecraft/u9/Impl"));
        value.visitEnd();
        t.visitEnd();
        inject(w, "onSend", "(IJ" + CI + ")V", "send(IJ)V");
        inject(w, "onTick", "(" + CI + ")V", "tick()V");
        w.visitEnd();
        return w.toByteArray();
    }

    static void inject(ClassWriter w, String name, String desc, String method) {
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PRIVATE, name, desc, null, null);
        AnnotationVisitor av = m.visitAnnotation(MixinRetargets.INJECT, false);
        AnnotationVisitor methods = av.visitArray("method");
        methods.visit(null, method);
        methods.visitEnd();
        AnnotationVisitor ats = av.visitArray("at");
        AnnotationVisitor point = ats.visitAnnotation(null, MixinRetargets.AT);
        point.visit("value", "HEAD");
        point.visitEnd();
        ats.visitEnd();
        av.visitEnd();
        m.visitCode();
        m.visitInsn(Opcodes.RETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
    }

    /** target with the mixin's method name+desc copied into it. */
    static byte[] merge(byte[] target, byte[] mixin, String name, String desc) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        ClassVisitor into = new ClassVisitor(Opcodes.ASM9, w) {
            @Override
            public void visitEnd() {
                new ClassReader(mixin).accept(new ClassVisitor(Opcodes.ASM9) {
                    @Override
                    public MethodVisitor visitMethod(int access, String n, String d, String signature, String[] exceptions) {
                        return n.equals(name) && d.equals(desc) ? w.visitMethod(access, n, d, signature, exceptions) : null;
                    }
                }, 0);
                super.visitEnd();
            }
        };
        new ClassReader(target).accept(into, 0);
        return w.toByteArray();
    }
}
