import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.objectweb.asm.*;

/**
 * StandinClasses.openFor JVMS 5.4.4 protected access checks:
 * 1. A stand-in extending a public loader/game superclass may invoke its protected superclass constructor (super(...)),
 *    call super.protectedMethod(), access protected static superclass members, and access protected instance members
 *    through itself (this / subclass receiver) — with zero unlinked errors and no AT grants needed.
 * 2. Cross-package private/package-private superclass constructors, `new Super()` of a protected superclass
 *    constructor, unrelated-receiver protected accesses (`((Super) other).protectedMember`), and protected accesses
 *    from an unrelated stand-in must ALL stay flagged as closed.
 */
final class JarPortStandinProtectedTest {

    public static void main(String[] args) throws Exception {
        Path scratch = Files.createDirectories(Path.of(args.length > 0 ? args[0] : ".runs/standin-prot-test").resolve("prot"));
        checkLegalSubclassAccess(scratch);
        checkIllegalAccessStillFlagged(scratch);
        JarPortTest.finish("JarPortStandinProtectedTest");
    }

    static GameDiff.Snap makeBaseSnap(String version) {
        GameDiff.Snap s = new GameDiff.Snap(version);
        s.loaderVersion = "20.5.0";
        GameDiff.Cls base = new GameDiff.Cls("p9/LoaderEvent", Opcodes.ACC_PUBLIC, "java/lang/Object", List.of(), true);
        base.methods.put("<init>()V", new GameDiff.Meth(base, "<init>", "()V", Opcodes.ACC_PROTECTED));
        base.methods.put("<init>(I)V", new GameDiff.Meth(base, "<init>", "(I)V", Opcodes.ACC_PRIVATE));
        base.methods.put("<init>(J)V", new GameDiff.Meth(base, "<init>", "(J)V", 0)); // package-private
        base.methods.put("protMethod()I", new GameDiff.Meth(base, "protMethod", "()I", Opcodes.ACC_PROTECTED));
        base.methods.put("protStatic()I", new GameDiff.Meth(base, "protStatic", "()I", Opcodes.ACC_PROTECTED | Opcodes.ACC_STATIC));
        base.fields.put("protField", new GameDiff.Fld(base, "protField", "I", Opcodes.ACC_PROTECTED));
        s.classes.put(base.name, base);
        return s;
    }

    static byte[] modUsing(String oldCls, String methodName, String methodDesc, boolean isStatic) {
        ClassWriter w = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        w.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "m9/Use", null, "java/lang/Object", null);
        MethodVisitor m = w.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "run", "(Lp9/LoaderEvent;)I", null, null);
        m.visitCode();
        if (isStatic) {
            m.visitMethodInsn(Opcodes.INVOKESTATIC, oldCls, methodName, methodDesc, false);
        } else {
            m.visitVarInsn(Opcodes.ALOAD, 0);
            m.visitMethodInsn(Opcodes.INVOKEVIRTUAL, oldCls, methodName, methodDesc, false);
        }
        m.visitInsn(Opcodes.IRETURN);
        m.visitMaxs(0, 0);
        m.visitEnd();
        w.visitEnd();
        return w.toByteArray();
    }

    static List<String> portWithStandin(Path scratch, String name, String standinClass, String standinSource, byte[] modClass) throws Exception {
        GameDiff.Snap a = makeBaseSnap("1.20.4");
        GameDiff.Snap b = makeBaseSnap("1.20.5");
        GameDiff.Cls old = new GameDiff.Cls("p9/OldEvent", Opcodes.ACC_PUBLIC, "p9/LoaderEvent", List.of(), false);
        old.methods.put("check()I", new GameDiff.Meth(old, "check", "()I", Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC));
        a.classes.put(old.name, old);

        Path kb = Files.createDirectories(scratch.resolve(name + "-kb"));
        Path fixes = kb.resolve("fixes.json");
        Files.writeString(fixes, "{\"rules\": []}");
        Path src = kb.resolve("standins/1.20.4-1.20.5/" + standinClass + ".java");
        Files.createDirectories(src.getParent());
        Files.writeString(src, standinSource);

        Path map = scratch.resolve(name + "-route.json");
        Files.writeString(map, "{}");
        JarPort port = new JarPort(a, b, map);
        port.fixes(fixes);

        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("m9/Use.class", modClass);
        files.put("META-INF/neoforge.mods.toml", "modLoader=\"javafml\"\n[[mods]]\nmodId=\"m9\"\n".getBytes(StandardCharsets.UTF_8));
        List<Map<String, Object>> runs = new ArrayList<>();
        port.port(JarPortTest.jar(files), name + ".jar", runs);
        return Json.array(runs.get(0).get("unlinked")).stream().map(String::valueOf).toList();
    }

    static void checkLegalSubclassAccess(Path scratch) throws Exception {
        // Stand-in extends LoaderEvent: invokes protected super(), super.protMethod(), protStatic(), and this.protField/this.protMethod().
        String legal = """
            package mmt.standin.p9;
            import p9.LoaderEvent;
            public class OldEvent extends LoaderEvent {
                public OldEvent() {
                    super();
                }
                public int ownRead() {
                    return this.protField + this.protMethod() + super.protMethod() + LoaderEvent.protStatic();
                }
                public static int check() {
                    return new OldEvent().ownRead();
                }
            }
            """;
        List<String> unlinked = portWithStandin(scratch, "legal", "p9/OldEvent", legal,
            modUsing("p9/OldEvent", "check", "()I", true));
        JarPortTest.expect(unlinked.isEmpty(),
            "legal protected superclass constructor, super call, static call, and self-receiver field/method pass: " + unlinked);
    }

    static void checkIllegalAccessStillFlagged(Path scratch) throws Exception {
        // 1. Private superclass constructor on loader class must stay flagged.
        String privCtor = """
            package mmt.standin.p9;
            import p9.LoaderEvent;
            public class OldEvent extends LoaderEvent {
                public OldEvent() {
                    super(1);
                }
                public static int check() {
                    return new OldEvent().hashCode();
                }
            }
            """;
        List<String> privUnlinked = portWithStandin(scratch, "priv-ctor", "p9/OldEvent", privCtor,
            modUsing("p9/OldEvent", "check", "()I", true));
        JarPortTest.expect(privUnlinked.stream().anyMatch(u -> u.contains("p9.LoaderEvent <init>(I)V")),
            "private superclass constructor must still be flagged: " + privUnlinked);

        // 2. Package-private superclass constructor must stay flagged.
        String pkgCtor = """
            package mmt.standin.p9;
            import p9.LoaderEvent;
            public class OldEvent extends LoaderEvent {
                public OldEvent() {
                    super(1L);
                }
                public static int check() {
                    return new OldEvent().hashCode();
                }
            }
            """;
        List<String> pkgUnlinked = portWithStandin(scratch, "pkg-ctor", "p9/OldEvent", pkgCtor,
            modUsing("p9/OldEvent", "check", "()I", true));
        JarPortTest.expect(pkgUnlinked.stream().anyMatch(u -> u.contains("p9.LoaderEvent <init>(J)V")),
            "package-private superclass constructor must still be flagged: " + pkgUnlinked);

        // 3. `new LoaderEvent()` (NOT super()) calling a protected constructor must stay flagged, even inside <init>.
        String newSuper = """
            package mmt.standin.p9;
            import p9.LoaderEvent;
            public class OldEvent extends LoaderEvent {
                public OldEvent() {
                    super();
                    new LoaderEvent();
                }
                public static int check() {
                    return new OldEvent().hashCode();
                }
            }
            """;
        List<String> newUnlinked = portWithStandin(scratch, "new-super", "p9/OldEvent", newSuper,
            modUsing("p9/OldEvent", "check", "()I", true));
        JarPortTest.expect(newUnlinked.stream().anyMatch(u -> u.contains("p9.LoaderEvent <init>()V")),
            "new LoaderEvent() calling protected constructor must still be flagged: " + newUnlinked);

        // 4. Unrelated receiver of superclass type accessing protected instance method/field must stay flagged.
        String unrelatedRecv = """
            package mmt.standin.p9;
            import p9.LoaderEvent;
            public class OldEvent extends LoaderEvent {
                public OldEvent() {
                    super();
                }
                public static int peekOther(LoaderEvent other) {
                    return other.protField + other.protMethod();
                }
                public static int check() {
                    return peekOther(new OldEvent());
                }
            }
            """;
        List<String> recvUnlinked = portWithStandin(scratch, "unrelated-recv", "p9/OldEvent", unrelatedRecv,
            modUsing("p9/OldEvent", "check", "()I", true));
        JarPortTest.expect(recvUnlinked.stream().anyMatch(u -> u.contains("p9.LoaderEvent protField"))
                && recvUnlinked.stream().anyMatch(u -> u.contains("p9.LoaderEvent protMethod()I")),
            "protected member accessed via unrelated superclass receiver must stay flagged: " + recvUnlinked);
    }
}
